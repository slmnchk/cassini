package eu.trustenvelope.model;

import java.util.List;

/** All data contracts in one place to keep the hackathon codebase easy to scan. */
public final class Models {
    private Models() {}

    public enum OsnmaStatus { AUTHENTICATED, INCONCLUSIVE, TAMPERED_OR_ABSENT }

    public enum GateState { CARGO_RELEASE_PERMITTED, SECURITY_HOLD_DISCREPANCY, PNT_SPOOF_LOCKED }

    public enum Verdict { ALLOW, HOLD, DENY }

    public enum Severity { OK, INFO, ALERT, CRITICAL }

    /** Where a piece of evidence came from. Synthetic fixtures are never relabelled as real. */
    public enum EvidenceSource { SYNTHETIC_FIXTURE, COPERNICUS_LIVE, RECORDED }

    public record GeoPoint(double lat, double lon) {}

    public record Vessel(String name, String imo, String type) {}

    public record Berth(String id, String name, GeoPoint center, double radiusM) {}

    public record OsnmaEvidence(OsnmaStatus status, String detail, EvidenceSource source) {}

    public record SarObservation(GeoPoint position, double errorBoundM, String note, EvidenceSource source) {}

    /** Last trusted fix + how long ago + vessel's max plausible speed. */
    public record MotionAnchor(GeoPoint position, double ageSeconds, double maxSpeedKnots) {}

    /** Payload a TOS/PCS would POST to /api/evaluate before releasing cargo. */
    public record EvaluationRequest(
            String requestId,
            Vessel vessel,
            Berth berth,
            GeoPoint claimedPosition,
            OsnmaEvidence osnma,
            SarObservation sar,
            MotionAnchor anchor,
            double positionToleranceM) {}

    public record LogLine(Severity severity, String message) {}

    public record Check(String name, boolean passed, String value) {}

    public record Comparison(Verdict naiveGeofence, Verdict osnmaOnly, Verdict trustEnvelope) {}

    public record EvaluationResult(
            GateState gate,
            List<String> reasonCodes,
            List<Check> checks,
            List<LogLine> log,
            Double sarDeltaM,
            Double reachableRadiusM,
            Double distanceFromAnchorM,
            Comparison comparison) {}

    public record Scenario(String id, String label, String title, String summary, EvaluationRequest request) {}

    public record ScenarioSummary(String id, String label, String title, String vessel) {}
}
