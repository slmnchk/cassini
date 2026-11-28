"""Cryptographic tests: authenticity, tampering, and expiration."""

import copy
import unittest
from datetime import datetime, timedelta, timezone

from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey

from backend.policy import evaluate
from backend.receipts import ReceiptSigner, verify_receipt
from backend.scenarios import get_scenario


class ReceiptTests(unittest.TestCase):
    def setUp(self):
        self.signer = ReceiptSigner(Ed25519PrivateKey.generate())
        _, bundle = get_scenario("normal")
        self.receipt = self.signer.sign_decision(bundle, evaluate(bundle))

    def test_valid_signature(self):
        self.assertTrue(verify_receipt(self.receipt, self.signer.public_key)["verified"])

    def test_changing_decision_breaks_signature(self):
        changed = copy.deepcopy(self.receipt)
        changed["claims"]["decision"] = "DENY"
        self.assertEqual(verify_receipt(changed, self.signer.public_key)["reason"], "SIGNATURE_INVALID")

    def test_changing_policy_breaks_signature(self):
        changed = copy.deepcopy(self.receipt)
        changed["claims"]["policy_id"] = "EVIL-POLICY"
        self.assertFalse(verify_receipt(changed, self.signer.public_key)["verified"])

    def test_expired_receipt_rejected(self):
        expiration = datetime.fromisoformat(self.receipt["claims"]["expires_at"])
        result = verify_receipt(self.receipt, self.signer.public_key,
                                now=expiration + timedelta(seconds=1))
        self.assertEqual(result, {"verified": False, "reason": "RECEIPT_EXPIRED"})

    def test_wrong_signer_rejected(self):
        other = Ed25519PrivateKey.generate().public_key()
        self.assertFalse(verify_receipt(self.receipt, other)["verified"])


if __name__ == "__main__":
    unittest.main()
