package eu.trustenvelope.copernicus;

import com.fasterxml.jackson.databind.ObjectMapper;
import eu.trustenvelope.model.Models.Berth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * REAL Copernicus Sentinel-1 integration via CDSE Sentinel Hub APIs:
 *  - Catalog API: most recent Sentinel-1 GRD acquisition over the Port of Hamburg
 *  - Process API: VV backscatter overlay image for the dashboard map
 *  - Process API: per-berth radar brightness check (simple threshold hull detector, NOT certified)
 * Successful results are cached in .runtime/ so the demo still works offline.
 */
@Service
public class Sentinel1Service {

    private static final Logger log = LoggerFactory.getLogger(Sentinel1Service.class);
    private static final Path CACHE_DIR = Path.of(".runtime");
    private static final Path CACHE_IMG = CACHE_DIR.resolve("s1-port.png");
    private static final Path CACHE_META = CACHE_DIR.resolve("s1-latest.json");
    private static final Duration TTL = Duration.ofMinutes(30);

    /** VV sigma0 above this (dB) counts as a strong metallic scatterer. */
    static final double BRIGHT_DB = -3.0;
    static final int HULL_MIN_PIXELS = 3;
    /** VV sigma0 below this (dB) counts as open water. */
    static final double WATER_DB = -15.0;
    /** A bright pixel counts as "on water" if at least this many of its 8 neighbours are water. */
    static final int WATER_NEIGHBOURS = 3;

    /** Water (< -15 dB) transparent, strong reflectors (> 0 dB) opaque amber, rest faint cyan. */
    private static final String VIS_EVALSCRIPT = """
            //VERSION=3
            function setup() { return { input: ["VV", "dataMask"], output: { bands: 4 } }; }
            function evaluatePixel(s) {
              if (!s.dataMask) return [0, 0, 0, 0];
              var db = 10 * Math.log10(Math.max(s.VV, 0.00001));
              if (db < -15) return [0, 0, 0, 0];
              if (db > 0) return [1.0, 0.82, 0.1, 1.0];
              var t = (db + 15) / 15;
              return [0.35, 0.85, 0.95, 0.12 + 0.33 * t];
            }
            """;

    private static final String BERTH_EVALSCRIPT = """
            //VERSION=3
            function setup() { return { input: ["VV", "dataMask"], output: { bands: 1, sampleType: "UINT8" } }; }
            function evaluatePixel(s) {
              if (!s.dataMask) return [0];
              var db = 10 * Math.log10(Math.max(s.VV, 0.000001));
              return [Math.max(1, Math.min(255, Math.round((db + 35) * 5)))];
            }
            """;

    private final CdseClient cdse;
    private final ObjectMapper json;
    private final double[] bbox;
    private final int lookbackDays;

    private Map<String, Object> cachedMeta;
    private byte[] cachedImage;
    private Instant cachedAt = Instant.EPOCH;

    public Sentinel1Service(CdseClient cdse, ObjectMapper json,
                            @Value("${cdse.port-bbox}") String bbox,
                            @Value("${cdse.lookback-days}") int lookbackDays) {
        this.cdse = cdse;
        this.json = json;
        this.bbox = Arrays.stream(bbox.split(",")).mapToDouble(s -> Double.parseDouble(s.trim())).toArray();
        this.lookbackDays = lookbackDays;
    }

    public boolean configured() {
        return cdse.configured();
    }

    /** Latest Sentinel-1 scene metadata over the port (live, else cached, else unavailable). */
    public synchronized Map<String, Object> latest() {
        if (cachedMeta != null && Instant.now().isBefore(cachedAt.plus(TTL))) {
            return withSource(cachedMeta, "COPERNICUS_LIVE (cached " + cachedAt + ")");
        }
        try {
            Map<String, Object> meta = fetchLatestScene();
            cachedMeta = meta;
            cachedAt = Instant.now();
            cachedImage = null;
            Files.createDirectories(CACHE_DIR);
            Files.writeString(CACHE_META, json.writeValueAsString(meta));
            return withSource(meta, "COPERNICUS_LIVE");
        } catch (Exception e) {
            String reason = describe(e);
            log.warn("Sentinel-1 live lookup failed: {}", reason);
            Map<String, Object> disk = readDiskMeta();
            if (disk != null) {
                Map<String, Object> m = withSource(disk, "CACHED_FROM_PREVIOUS_LIVE_RUN");
                m.put("liveError", reason);
                return m;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("available", false);
            m.put("configured", cdse.configured());
            m.put("reason", reason);
            m.put("bbox", bbox);
            return m;
        }
    }

    /** PNG VV-backscatter overlay for the port bbox. */
    public synchronized Optional<byte[]> portImage() {
        if (cachedImage != null && Instant.now().isBefore(cachedAt.plus(TTL))) {
            return Optional.of(cachedImage);
        }
        try {
            Map<String, Object> meta = latest();
            String sceneTime = (String) meta.get("datetime");
            Instant to = sceneTime != null ? Instant.parse(sceneTime).plus(1, ChronoUnit.HOURS) : Instant.now();
            Instant from = to.minus(lookbackDays, ChronoUnit.DAYS);
            int width = 900;
            double widthM = (bbox[2] - bbox[0]) * 111_320 * Math.cos(Math.toRadians((bbox[1] + bbox[3]) / 2));
            double heightM = (bbox[3] - bbox[1]) * 111_320;
            int height = (int) Math.round(width * heightM / widthM);
            byte[] png = cdse.process(processBody(bbox, from, to, width, height, VIS_EVALSCRIPT));
            cachedImage = png;
            Files.createDirectories(CACHE_DIR);
            Files.write(CACHE_IMG, png);
            return Optional.of(png);
        } catch (Exception e) {
            log.warn("Sentinel-1 image failed: {}", describe(e));
            try {
                if (Files.exists(CACHE_IMG)) return Optional.of(Files.readAllBytes(CACHE_IMG));
            } catch (Exception ignored) { }
            return Optional.empty();
        }
    }

    /** Radar brightness check inside a ~300 m box around the berth (10 m pixels). */
    public Map<String, Object> berthCheck(Berth berth) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("berth", berth.id());
        out.put("method", "Sentinel-1 VV sigma0 > " + BRIGHT_DB + " dB with >= " + WATER_NEIGHBOURS
                + " of 8 neighbours < " + WATER_DB + " dB (bright object on water), >= " + HULL_MIN_PIXELS
                + " px. Experimental, not calibrated per berth.");
        try {
            double halfM = 150;
            double dLat = halfM / 111_320;
            double dLon = halfM / (111_320 * Math.cos(Math.toRadians(berth.center().lat())));
            double[] box = {berth.center().lon() - dLon, berth.center().lat() - dLat,
                    berth.center().lon() + dLon, berth.center().lat() + dLat};
            Instant to = Instant.now();
            Instant from = to.minus(lookbackDays, ChronoUnit.DAYS);
            byte[] png = cdse.process(processBody(box, from, to, 30, 30, BERTH_EVALSCRIPT));
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
            Raster r = img.getRaster();
            int w = r.getWidth(), h = r.getHeight();
            double[][] dbs = new double[h][w];
            boolean[][] ok = new boolean[h][w];
            int valid = 0, bright = 0, water = 0, brightOnWater = 0;
            double maxDb = -99;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int v = r.getSample(x, y, 0);
                    if (v == 0) continue;
                    ok[y][x] = true;
                    valid++;
                    dbs[y][x] = v / 5.0 - 35;
                    maxDb = Math.max(maxDb, dbs[y][x]);
                    if (dbs[y][x] > BRIGHT_DB) bright++;
                    if (dbs[y][x] < WATER_DB) water++;
                }
            }
            double sumX = 0, sumY = 0;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if (!ok[y][x] || dbs[y][x] <= BRIGHT_DB) continue;
                    int wn = 0;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int nx = x + dx, ny = y + dy;
                            if ((dx != 0 || dy != 0) && nx >= 0 && ny >= 0 && nx < w && ny < h
                                    && ok[ny][nx] && dbs[ny][nx] < WATER_DB) wn++;
                        }
                    }
                    if (wn >= WATER_NEIGHBOURS) {
                        brightOnWater++;
                        sumX += x;
                        sumY += y;
                    }
                }
            }
            out.put("source", "COPERNICUS_LIVE");
            out.put("validPixels", valid);
            out.put("brightPixels", bright);
            out.put("waterPixels", water);
            out.put("brightOnWater", brightOnWater);
            out.put("maxVvDb", Math.round(maxDb * 10) / 10.0);
            out.put("hullLikely", brightOnWater >= HULL_MIN_PIXELS);
            if (brightOnWater > 0) {
                double cx = (sumX / brightOnWater + 0.5) / w;
                double cy = (sumY / brightOnWater + 0.5) / h;
                out.put("brightCentroid", Map.of(
                        "lat", box[3] - cy * (box[3] - box[1]),
                        "lon", box[0] + cx * (box[2] - box[0])));
            }
            out.put("fetchedAt", Instant.now().toString());
            writeBerthCache(berth.id(), out);
        } catch (Exception e) {
            String reason = describe(e);
            log.warn("Sentinel-1 berth check {} failed: {}", berth.id(), reason);
            Map<String, Object> disk = readBerthCache(berth.id());
            if (disk != null) {
                Map<String, Object> m = withSource(disk, "CACHED_FROM_PREVIOUS_LIVE_RUN");
                m.put("liveError", reason);
                return m;
            }
            out.put("source", "UNAVAILABLE");
            out.put("reason", reason);
        }
        return out;
    }

    private static Path berthCachePath(String berthId) {
        return CACHE_DIR.resolve("s1-berth-" + berthId.replaceAll("[^A-Za-z0-9_-]", "_") + ".json");
    }

    private void writeBerthCache(String berthId, Map<String, Object> result) {
        try {
            Files.createDirectories(CACHE_DIR);
            Files.writeString(berthCachePath(berthId), json.writeValueAsString(result));
        } catch (Exception e) {
            log.warn("Could not write berth cache for {}: {}", berthId, e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readBerthCache(String berthId) {
        try {
            Path p = berthCachePath(berthId);
            if (Files.exists(p)) return json.readValue(Files.readString(p), Map.class);
        } catch (Exception ignored) { }
        return null;
    }

    // ---------------------------------------------------------------- internals

    @SuppressWarnings("unchecked")
    private Map<String, Object> fetchLatestScene() {
        Instant to = Instant.now();
        Instant from = to.minus(lookbackDays, ChronoUnit.DAYS);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("bbox", bbox);
        body.put("datetime", from.truncatedTo(ChronoUnit.SECONDS) + "/" + to.truncatedTo(ChronoUnit.SECONDS));
        body.put("collections", List.of("sentinel-1-grd"));
        body.put("limit", 50);
        Map<String, Object> resp = cdse.catalogSearch(body);
        List<Map<String, Object>> features = resp == null ? List.of()
                : (List<Map<String, Object>>) resp.getOrDefault("features", List.of());
        if (features.isEmpty()) {
            throw new IllegalStateException("No Sentinel-1 GRD scene over the port in the last " + lookbackDays + " days");
        }
        Map<String, Object> newest = features.stream()
                .max(Comparator.comparing(f -> String.valueOf(((Map<String, Object>) f.get("properties")).get("datetime"))))
                .orElseThrow();
        Map<String, Object> p = (Map<String, Object>) newest.get("properties");
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("available", true);
        meta.put("sceneId", newest.get("id"));
        meta.put("datetime", p.get("datetime"));
        meta.put("platform", p.getOrDefault("platform", "sentinel-1"));
        meta.put("instrumentMode", p.getOrDefault("sar:instrument_mode", "IW"));
        meta.put("orbitState", p.getOrDefault("sat:orbit_state", "unknown"));
        meta.put("polarizations", p.getOrDefault("sar:polarizations", List.of()));
        meta.put("scenesInWindow", features.size());
        meta.put("lookbackDays", lookbackDays);
        meta.put("bbox", bbox);
        meta.put("fetchedAt", Instant.now().toString());
        return meta;
    }

    private static Map<String, Object> processBody(double[] box, Instant from, Instant to, int w, int h, String evalscript) {
        Map<String, Object> dataFilter = new LinkedHashMap<>();
        dataFilter.put("timeRange", Map.of("from", from.truncatedTo(ChronoUnit.SECONDS).toString(),
                "to", to.truncatedTo(ChronoUnit.SECONDS).toString()));
        dataFilter.put("mosaickingOrder", "mostRecent");
        dataFilter.put("acquisitionMode", "IW");
        dataFilter.put("resolution", "HIGH");

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", "sentinel-1-grd");
        data.put("dataFilter", dataFilter);
        data.put("processing", Map.of("orthorectify", true, "backCoeff", "SIGMA0_ELLIPSOID"));

        Map<String, Object> input = Map.of(
                "bounds", Map.of("bbox", box,
                        "properties", Map.of("crs", "http://www.opengis.net/def/crs/OGC/1.3/CRS84")),
                "data", List.of(data));
        Map<String, Object> output = Map.of("width", w, "height", h,
                "responses", List.of(Map.of("identifier", "default", "format", Map.of("type", "image/png"))));
        return Map.of("input", input, "output", output, "evalscript", evalscript);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readDiskMeta() {
        try {
            if (Files.exists(CACHE_META)) return json.readValue(Files.readString(CACHE_META), Map.class);
        } catch (Exception ignored) { }
        return null;
    }

    private static Map<String, Object> withSource(Map<String, Object> meta, String source) {
        Map<String, Object> m = new LinkedHashMap<>(meta);
        m.put("source", source);
        return m;
    }

    private static String describe(Exception e) {
        if (e instanceof RestClientResponseException r) {
            String body = r.getResponseBodyAsString();
            return "HTTP " + r.getStatusCode().value() + ": " + (body.length() > 300 ? body.substring(0, 300) : body);
        }
        return e.getClass().getSimpleName() + ": " + e.getMessage();
    }
}
