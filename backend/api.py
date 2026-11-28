"""FastAPI app with a single-process, dependency-free operator dashboard."""

from pathlib import Path

from fastapi import FastAPI, HTTPException
from fastapi.responses import FileResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel

from .policy import evaluate
from .receipts import ReceiptSigner, verify_receipt
from .scenarios import get_scenario, list_scenarios


ROOT = Path(__file__).resolve().parents[1]
signer = ReceiptSigner.from_development_key()

app = FastAPI(
    title="TrustEnvelope - PNT Trust Firewall",
    description="Scenario-driven, fail-closed PNT action gate. Synthetic GNSS evidence is clearly labeled.",
    version="0.1.0",
)
app.mount("/static", StaticFiles(directory=ROOT / "frontend"), name="static")


class VerificationRequest(BaseModel):
    receipt: dict


@app.get("/", include_in_schema=False)
def index():
    return FileResponse(ROOT / "frontend" / "index.html")


@app.get("/api/health")
def health():
    return {"status": "ok", "mode": "synthetic-evidence-demo", "version": "0.1.0"}


@app.get("/api/scenarios")
def scenarios():
    return list_scenarios()


@app.get("/api/public-key")
def public_key():
    return {"algorithm": "Ed25519", "public_key_base64": signer.public_key_base64(),
            "environment": "development-key-not-hardware-attested"}


@app.post("/api/scenarios/{scenario_id}/run")
def run_scenario(scenario_id: str):
    try:
        metadata, bundle = get_scenario(scenario_id)
    except KeyError:
        raise HTTPException(status_code=404, detail="Unknown scenario") from None

    policy_result = evaluate(bundle)
    receipt = signer.sign_decision(bundle, policy_result)
    return {
        "scenario": metadata,
        "evidence": bundle.model_dump(mode="json"),
        "policy": policy_result.model_dump(mode="json"),
        "receipt": receipt,
        "verification": verify_receipt(receipt, signer.public_key),
        "notice": "All OSNMA statuses and independent observations in these scenarios are synthetic fixtures.",
    }


@app.post("/api/verify")
def verify_endpoint(request: VerificationRequest):
    return verify_receipt(request.receipt, signer.public_key)
