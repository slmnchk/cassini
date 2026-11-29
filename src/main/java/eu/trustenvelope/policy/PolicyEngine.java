package eu.trustenvelope.policy;

import eu.trustenvelope.model.Models.*;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Fail-closed decision engine. Cargo is released only if ALL three independent checks pass:
 * 1) Galileo OSNMA authenticates the navigation message,
 * 2) Copernicus Sentinel-1 SAR sees a hull close to the claimed position,
 * 3) the claimed position is kinematically reachable from the last trusted fix.
 */
@Service
public class PolicyEngine {

    public EvaluationResult evaluate(EvaluationRequest r) {
        List<String> reasons = new ArrayList<>();
        List<Check> checks = new ArrayList<>();
        List<LogLine> log = new ArrayList<>();

        log.add(new LogLine(Severity.INFO, "Cargo-release request %s for %s (IMO %s) at %s"
                .formatted(r.requestId(), r.vessel().name(), r.vessel().imo(), r.berth().name())));

        boolean claimedInBerth = GeoUtil.haversineM(r.claimedPosition(), r.berth().center()) <= r.berth().radiusM();

        // 1) Galileo OSNMA
        OsnmaStatus osnma = r.osnma() == null ? OsnmaStatus.TAMPERED_OR_ABSENT : r.osnma().status();
        boolean osnmaOk = osnma == OsnmaStatus.AUTHENTICATED;
        checks.add(new Check("Galileo OSNMA", osnmaOk, osnma.name()));
        switch (osnma) {
            case AUTHENTICATED -> log.add(new LogLine(Severity.OK, "OSNMA signature verified (TESLA chain + key root OK)."));
            case INCONCLUSIVE -> {
                reasons.add("OSNMA_INCONCLUSIVE");
                log.add(new LogLine(Severity.ALERT, "OSNMA inconclusive: " + detail(r.osnma())));
            }
            case TAMPERED_OR_ABSENT -> {
                reasons.add("OSNMA_AUTHENTICATION_FAILED");
                log.add(new LogLine(Severity.CRITICAL, "Galileo OSNMA cryptographic check failed! Terrestrial spoofing suspected. " + detail(r.osnma())));
            }
        }

        // 2) Copernicus Sentinel-1 SAR physical corroboration
        Double sarDelta = null;
        boolean sarOk = false;
        if (r.sar() == null || r.sar().position() == null) {
            reasons.add("SAR_CORROBORATION_MISSING");
            checks.add(new Check("Sentinel-1 SAR Δd", false, "no hull detected"));
            log.add(new LogLine(Severity.ALERT, "Sentinel-1 radar: no hull found near the claimed position."));
        } else {
            double d = GeoUtil.haversineM(r.claimedPosition(), r.sar().position());
            double tolerance = r.positionToleranceM() + r.sar().errorBoundM();
            sarDelta = GeoUtil.round1(d);
            sarOk = d <= tolerance;
            checks.add(new Check("Sentinel-1 SAR Δd", sarOk, formatDistance(d) + " (tol " + formatDistance(tolerance) + ")"));
            if (sarOk) {
                log.add(new LogLine(Severity.OK, "Physical radar hull confirmed within safety envelope (Δd = %s).".formatted(formatDistance(d))));
            } else {
                reasons.add("SAR_POSITION_CONFLICT");
                log.add(new LogLine(Severity.ALERT, "Sentinel-1 radar detects discrepancy: physical vessel located %s from claimed berth position."
                        .formatted(formatDistance(d))));
            }
        }

        // 3) Kinematic reachability envelope
        Double radius = null;
        Double fromAnchor = null;
        boolean reachOk = false;
        if (r.anchor() == null) {
            reasons.add("TRUSTED_MOTION_ANCHOR_MISSING");
            checks.add(new Check("Kinematic envelope", false, "no trusted anchor"));
        } else {
            double rad = r.anchor().maxSpeedKnots() * GeoUtil.KNOT_MPS * r.anchor().ageSeconds();
            double dist = GeoUtil.haversineM(r.anchor().position(), r.claimedPosition());
            radius = GeoUtil.round1(rad);
            fromAnchor = GeoUtil.round1(dist);
            reachOk = dist <= rad;
            checks.add(new Check("Kinematic envelope", reachOk,
                    "%s needed, %s reachable".formatted(formatDistance(dist), formatDistance(rad))));
            if (reachOk) {
                log.add(new LogLine(Severity.OK, "Claimed position reachable from last trusted fix."));
            } else {
                reasons.add("POSITION_NOT_KINEMATICALLY_REACHABLE");
                log.add(new LogLine(Severity.ALERT, "Vessel cannot physically reach claimed berth: %s in %.0f s at ≤ %.1f kn."
                        .formatted(formatDistance(dist), r.anchor().ageSeconds(), r.anchor().maxSpeedKnots())));
            }
        }

        if (!claimedInBerth) {
            reasons.add("CLAIMED_POSITION_OUTSIDE_BERTH");
        }

        GateState gate;
        if (osnma == OsnmaStatus.TAMPERED_OR_ABSENT) {
            gate = GateState.PNT_SPOOF_LOCKED;
        } else if (!reasons.isEmpty()) {
            gate = GateState.SECURITY_HOLD_DISCREPANCY;
        } else {
            gate = GateState.CARGO_RELEASE_PERMITTED;
            reasons.add("ALL_POLICY_REQUIREMENTS_MET");
        }

        Severity finalSeverity = switch (gate) {
            case CARGO_RELEASE_PERMITTED -> Severity.OK;
            case SECURITY_HOLD_DISCREPANCY -> Severity.ALERT;
            case PNT_SPOOF_LOCKED -> Severity.CRITICAL;
        };
        log.add(new LogLine(finalSeverity, "GATEWAY DECISION: " + gate));

        Verdict naive = claimedInBerth ? Verdict.ALLOW : Verdict.DENY;
        Verdict osnmaOnly = claimedInBerth && osnmaOk ? Verdict.ALLOW
                : (osnma == OsnmaStatus.INCONCLUSIVE ? Verdict.HOLD : Verdict.DENY);
        Verdict te = switch (gate) {
            case CARGO_RELEASE_PERMITTED -> Verdict.ALLOW;
            case SECURITY_HOLD_DISCREPANCY -> Verdict.HOLD;
            case PNT_SPOOF_LOCKED -> Verdict.DENY;
        };

        return new EvaluationResult(gate, List.copyOf(reasons), checks, log, sarDelta, radius, fromAnchor,
                new Comparison(naive, osnmaOnly, te));
    }

    private static String detail(OsnmaEvidence e) {
        return e == null || e.detail() == null ? "no OSNMA data" : e.detail();
    }

    static String formatDistance(double m) {
        return m >= 1000 ? "%.1f km".formatted(m / 1000) : "%.0f m".formatted(m);
    }
}
