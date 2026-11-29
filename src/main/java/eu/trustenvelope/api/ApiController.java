package eu.trustenvelope.api;

import eu.trustenvelope.copernicus.Sentinel1Service;
import eu.trustenvelope.model.Models.*;
import eu.trustenvelope.policy.PolicyEngine;
import eu.trustenvelope.receipt.ReceiptService;
import eu.trustenvelope.scenario.ScenarioRepository;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ApiController {

    private static final String NOTICE = "Scenario OSNMA statuses, vessel claims and SAR detections are SYNTHETIC fixtures. "
            + "Sentinel-1 data under /api/sentinel1 is fetched live from Copernicus Data Space Ecosystem.";

    private final ScenarioRepository scenarios;
    private final PolicyEngine policy;
    private final ReceiptService receipts;
    private final Sentinel1Service sentinel1;

    public ApiController(ScenarioRepository scenarios, PolicyEngine policy,
                         ReceiptService receipts, Sentinel1Service sentinel1) {
        this.scenarios = scenarios;
        this.policy = policy;
        this.receipts = receipts;
        this.sentinel1 = sentinel1;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("status", "ok", "version", "0.2.0",
                "mode", "decision-level-prototype",
                "copernicusConfigured", sentinel1.configured());
    }

    @GetMapping("/scenarios")
    public List<ScenarioSummary> scenarios() {
        return scenarios.list();
    }

    @GetMapping("/scenarios/{id}")
    public Map<String, Object> scenario(@PathVariable String id) {
        Scenario s = scenarios.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown scenario " + id));
        Map<String, Object> out = evaluateInternal(s.request());
        out.put("scenario", Map.of("id", s.id(), "title", s.title(), "summary", s.summary()));
        return out;
    }

    /** Integration point for a TOS / Port Community System before cargo release. */
    @PostMapping("/evaluate")
    public Map<String, Object> evaluate(@RequestBody EvaluationRequest request) {
        if (request.vessel() == null || request.berth() == null || request.claimedPosition() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "vessel, berth and claimedPosition are required");
        }
        return evaluateInternal(request);
    }

    @GetMapping("/berths")
    public List<Berth> berths() {
        return scenarios.berths();
    }

    @GetMapping("/public-key")
    public Map<String, Object> publicKey() {
        return Map.of("algorithm", "Ed25519", "public_key_base64", receipts.publicKeyBase64(),
                "environment", "development-key-not-hardware-attested");
    }

    @PostMapping("/verify")
    public Map<String, Object> verify(@RequestBody Map<String, Object> receipt) {
        return receipts.verify(receipt);
    }

    // ------------------------------------------------------------ Copernicus Sentinel-1 (live)

    @GetMapping("/sentinel1/latest")
    public Map<String, Object> sentinel1Latest() {
        return sentinel1.latest();
    }

    @GetMapping(value = "/sentinel1/port-image.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> sentinel1Image() {
        return sentinel1.portImage()
                .map(png -> ResponseEntity.ok().cacheControl(CacheControl.noCache())
                        .contentType(MediaType.IMAGE_PNG).body(png))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build());
    }

    @GetMapping("/sentinel1/berth-check")
    public Map<String, Object> berthCheck(@RequestParam(defaultValue = "B4") String berth) {
        Berth b = scenarios.berth(berth)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown berth " + berth));
        return sentinel1.berthCheck(b);
    }

    private Map<String, Object> evaluateInternal(EvaluationRequest request) {
        EvaluationResult result = policy.evaluate(request);
        Map<String, Object> receipt = receipts.sign(request, result);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("request", request);
        out.put("result", result);
        out.put("receipt", receipt);
        out.put("notice", NOTICE);
        return out;
    }
}
