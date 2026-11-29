package eu.trustenvelope.scenario;

import eu.trustenvelope.model.Models.*;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Deterministic, clearly SYNTHETIC demo fixtures (Port of Hamburg).
 * Vessel names/IMOs are invented. OSNMA statuses and SAR detections here are simulated;
 * live Sentinel-1 data is served separately by /api/sentinel1/*.
 */
@Repository
public class ScenarioRepository {

    private static final EvidenceSource SYN = EvidenceSource.SYNTHETIC_FIXTURE;
    private final Map<String, Scenario> scenarios = new LinkedHashMap<>();

    public ScenarioRepository() {
        Berth b1 = new Berth("B1", "Berth 1", new GeoPoint(53.5410, 9.9800), 120);
        Berth b2 = new Berth("B2", "Berth 2", new GeoPoint(53.5350, 9.9650), 120);
        Berth b3 = new Berth("B3", "Berth 3", new GeoPoint(53.5372, 9.9690), 120);
        Berth b4 = new Berth("B4", "Berth 4", new GeoPoint(53.5385, 9.9720), 120);

        add(new Scenario("A", "A", "Normal / legitimate operation",
                "OSNMA authenticated, Sentinel-1 sees the hull at the berth, position reachable.",
                new EvaluationRequest("REQ-A-001",
                        new Vessel("MV Nordic Star", "9812345", "Container Carrier"), b4,
                        new GeoPoint(53.5385, 9.9720),
                        new OsnmaEvidence(OsnmaStatus.AUTHENTICATED, "Signature valid, key root OK.", SYN),
                        new SarObservation(new GeoPoint(53.53866, 9.9720), 20, "Hull detected at Berth 4", SYN),
                        new MotionAnchor(new GeoPoint(53.53866, 9.9720), 600, 2),
                        30)));

        add(new Scenario("B", "B", "Discrepancy / dark fleet simulation",
                "AIS claims Berth 2, OSNMA inconclusive, radar finds the tanker at the outer anchorage.",
                new EvaluationRequest("REQ-B-002",
                        new Vessel("MV Baltic Rogue", "9345678", "Crude Oil Tanker"), b2,
                        new GeoPoint(53.5350, 9.9650),
                        new OsnmaEvidence(OsnmaStatus.INCONCLUSIVE, "Low C/N0 ratio, intermittent telemetry.", SYN),
                        new SarObservation(new GeoPoint(53.5520, 9.8500), 20, "Berth 2 empty; hull at outer anchorage", SYN),
                        new MotionAnchor(new GeoPoint(53.5520, 9.8500), 900, 12),
                        30)));

        add(new Scenario("C", "C", "Active spoofing / replay attack",
                "Navigation message fails OSNMA (fake ephemeris); hull drifting in the fairway.",
                new EvaluationRequest("REQ-C-003",
                        new Vessel("MV Phantom Tide", "9123890", "Bulk Cargo"), b1,
                        new GeoPoint(53.5410, 9.9800),
                        new OsnmaEvidence(OsnmaStatus.TAMPERED_OR_ABSENT, "MAC verification failed; ephemeris not authenticated.", SYN),
                        new SarObservation(new GeoPoint(53.5453, 9.9800), 20, "Hull in fairway, 480 m from berth", SYN),
                        new MotionAnchor(new GeoPoint(53.5453, 9.9800), 120, 4),
                        30)));

        add(new Scenario("D", "D", "Authentic signal, lying transponder",
                "OSNMA is valid, but the reported fix is false. Only Copernicus SAR catches it - why both layers are needed.",
                new EvaluationRequest("REQ-D-004",
                        new Vessel("MV Silent Meridian", "9456701", "General Cargo"), b3,
                        new GeoPoint(53.5372, 9.9690),
                        new OsnmaEvidence(OsnmaStatus.AUTHENTICATED, "Signature valid, key root OK.", SYN),
                        new SarObservation(new GeoPoint(53.5440, 9.9545), 20, "Hull 1.2 km upstream of claimed berth", SYN),
                        new MotionAnchor(new GeoPoint(53.5440, 9.9545), 300, 6),
                        30)));
    }

    private void add(Scenario s) {
        scenarios.put(s.id(), s);
    }

    public List<ScenarioSummary> list() {
        return scenarios.values().stream()
                .map(s -> new ScenarioSummary(s.id(), s.label(), s.title(), s.request().vessel().name()))
                .toList();
    }

    public List<Berth> berths() {
        return scenarios.values().stream().map(s -> s.request().berth()).distinct()
                .sorted(java.util.Comparator.comparing(Berth::id)).toList();
    }

    public Optional<Berth> berth(String id) {
        return berths().stream().filter(b -> b.id().equalsIgnoreCase(id)).findFirst();
    }

    public Optional<Scenario> find(String id) {
        return Optional.ofNullable(scenarios.get(id.toUpperCase()));
    }
}
