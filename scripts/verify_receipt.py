"""Standalone Ed25519 receipt verifier, independent of the API implementation.

Usage:
  python3 scripts/verify_receipt.py --receipt ./receipt.json --public-key BASE64

Get the public-key string from GET /api/public-key. The receipt can be copied
from the UI's JSON panel. This script proves record integrity and freshness,
not the physical truth of the evidence.
"""

import argparse
import base64
import json
import sys
from datetime import datetime, timezone
from pathlib import Path

from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--receipt", type=Path, required=True)
    parser.add_argument("--public-key", required=True, help="Base64 Ed25519 public key from /api/public-key")
    args = parser.parse_args()

    receipt = json.loads(args.receipt.read_text(encoding="utf-8"))
    claims = receipt["claims"]
    canonical = json.dumps(claims, sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
    public_key = Ed25519PublicKey.from_public_bytes(base64.b64decode(args.public_key, validate=True))
    try:
        public_key.verify(base64.b64decode(receipt["signature_b64"], validate=True), canonical)
    except (InvalidSignature, ValueError):
        print("DENY: receipt signature is INVALID")
        return 1

    expires_at = datetime.fromisoformat(claims["expires_at"])
    if expires_at.tzinfo is None or datetime.now(timezone.utc) >= expires_at:
        print("DENY: receipt has EXPIRED or has an invalid timestamp")
        return 1

    print("VERIFIED: signature and expiry checks pass")
    print(f"Decision: {claims['decision']} | Operation: {claims['operation']} | Policy: {claims['policy_id']}")
    print("CAVEAT: this does not prove physical location or sensor provenance")
    return 0


if __name__ == "__main__":
    sys.exit(main())
