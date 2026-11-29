package eu.trustenvelope.policy;

import eu.trustenvelope.model.Models.*;
import eu.trustenvelope.receipt.ReceiptService;
import eu.trustenvelope.scenario.ScenarioRepository;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PolicyEngineTest {

    private final ScenarioRepository repo = new ScenarioRepository();
    private final PolicyEngine engine = new PolicyEngine();

    private EvaluationResult run(String id) {
        return engine.evaluate(repo.find(id).orElseThrow().request());
    }

    @Test
    void scenarioA_isPermitted() {
        EvaluationResult r = run("A");
        assertEquals(GateState.CARGO_RELEASE_PERMITTED, r.gate());
        assertTrue(r.sarDeltaM() < 25);
    }

    @Test
    void scenarioB_isHeldForDiscrepancy() {
        EvaluationResult r = run("B");
        assertEquals(GateState.SECURITY_HOLD_DISCREPANCY, r.gate());
        assertTrue(r.reasonCodes().contains("SAR_POSITION_CONFLICT"));
        assertEquals(7.8, r.sarDeltaM() / 1000, 0.1);
    }

    @Test
    void scenarioC_isSpoofLocked() {
        EvaluationResult r = run("C");
        assertEquals(GateState.PNT_SPOOF_LOCKED, r.gate());
        assertEquals(480, r.sarDeltaM(), 10);
    }

    @Test
    void scenarioD_onlySarCatchesIt() {
        EvaluationResult r = run("D");
        assertEquals(Verdict.ALLOW, r.comparison().naiveGeofence());
        assertEquals(Verdict.ALLOW, r.comparison().osnmaOnly());
        assertEquals(GateState.SECURITY_HOLD_DISCREPANCY, r.gate());
    }

    @Test
    void receiptRoundTripAndTamperDetection() throws Exception {
        ReceiptService rs = new ReceiptService();
        EvaluationRequest req = repo.find("B").orElseThrow().request();
        Map<String, Object> receipt = rs.sign(req, engine.evaluate(req));
        assertEquals(true, rs.verify(receipt).get("verified"));

        @SuppressWarnings("unchecked")
        Map<String, Object> claims = new java.util.TreeMap<>((Map<String, Object>) receipt.get("claims"));
        claims.put("gate", "CARGO_RELEASE_PERMITTED");
        Map<String, Object> forged = Map.of("claims", claims, "signature_b64", receipt.get("signature_b64"));
        assertEquals(false, rs.verify(forged).get("verified"));
    }
}
