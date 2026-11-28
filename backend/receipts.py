"""Cryptographically signed decision receipts; development keys only."""

import base64
import hashlib
import json
import os
from datetime import datetime, timedelta, timezone
from pathlib import Path
from uuid import uuid4

from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey, Ed25519PublicKey

from .models import ObservationBundle, PolicyResult


PROJECT_ROOT = Path(__file__).resolve().parents[1]
PRIVATE_KEY_PATH = PROJECT_ROOT / ".runtime" / "demo_ed25519_private.pem"


def canonical_bytes(value: dict) -> bytes:
    return json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode("utf-8")


class ReceiptSigner:
    def __init__(self, private_key: Ed25519PrivateKey):
        self._key = private_key
        self.public_key = private_key.public_key()

    @classmethod
    def from_development_key(cls, path: Path = PRIVATE_KEY_PATH) -> "ReceiptSigner":
        path.parent.mkdir(parents=True, exist_ok=True)
        if path.exists():
            key = serialization.load_pem_private_key(path.read_bytes(), password=None)
            if not isinstance(key, Ed25519PrivateKey):
                raise ValueError("Unsupported development signing key")
            return cls(key)

        key = Ed25519PrivateKey.generate()
        private_pem = key.private_bytes(
            encoding=serialization.Encoding.PEM,
            format=serialization.PrivateFormat.PKCS8,
            encryption_algorithm=serialization.NoEncryption(),
        )
        flags = os.O_WRONLY | os.O_CREAT | os.O_EXCL
        fd = os.open(path, flags, 0o600)
        try:
            with os.fdopen(fd, "wb") as handle:
                handle.write(private_pem)
        except Exception:
            path.unlink(missing_ok=True)
            raise
        return cls(key)

    def public_key_base64(self) -> str:
        raw = self.public_key.public_bytes(
            encoding=serialization.Encoding.Raw,
            format=serialization.PublicFormat.Raw,
        )
        return base64.b64encode(raw).decode("ascii")

    def sign_decision(self, bundle: ObservationBundle, result: PolicyResult) -> dict:
        now = datetime.now(timezone.utc)
        evidence_sha256 = hashlib.sha256(canonical_bytes(bundle.model_dump(mode="json"))).hexdigest()
        claims = {
            "schema": "trustenvelope-demo-receipt-v1",
            "receipt_id": str(uuid4()),
            "asset_id": bundle.asset_id,
            "operation": bundle.operation,
            "decision": result.decision.value,
            "reason_codes": result.reasons,
            "policy_id": bundle.policy_id,
            "nav_auth_state": result.nav_state.value,
            "nav_evidence_source": result.evidence_source,
            "envelope_radius_m": result.envelope_radius_m,
            "envelope_contained": result.envelope_entirely_inside_geofence,
            "evidence_sha256": evidence_sha256,
            "issued_at": now.isoformat(),
            "expires_at": (now + timedelta(minutes=5)).isoformat(),
            "signing_environment": "DEVELOPMENT_DEMO_NOT_HARDWARE_ATTESTED",
        }
        signature = self._key.sign(canonical_bytes(claims))
        return {"claims": claims, "signature_b64": base64.b64encode(signature).decode("ascii")}


def verify_receipt(receipt: dict, public_key: Ed25519PublicKey, now: datetime | None = None) -> dict:
    """Independently check signature and expiry; not a proof of the underlying sensor's truth."""
    try:
        claims = receipt["claims"]
        signature = base64.b64decode(receipt["signature_b64"], validate=True)
        if not isinstance(claims, dict):
            return {"verified": False, "reason": "INVALID_CLAIMS"}
        public_key.verify(signature, canonical_bytes(claims))
    except (KeyError, ValueError, TypeError, InvalidSignature):
        return {"verified": False, "reason": "SIGNATURE_INVALID"}

    try:
        expiration = datetime.fromisoformat(claims["expires_at"])
        if expiration.tzinfo is None:
            return {"verified": False, "reason": "INVALID_EXPIRATION"}
        now = now or datetime.now(timezone.utc)
        if now >= expiration:
            return {"verified": False, "reason": "RECEIPT_EXPIRED"}
    except (KeyError, ValueError, TypeError):
        return {"verified": False, "reason": "INVALID_EXPIRATION"}

    return {"verified": True, "reason": "SIGNATURE_AND_EXPIRY_VALID"}
