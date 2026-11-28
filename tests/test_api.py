"""End-to-end HTTP surface tests without a browser or running server."""

import unittest

from fastapi.testclient import TestClient

from backend.api import app


class APITests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.client = TestClient(app)

    def test_index_and_health(self):
        self.assertEqual(self.client.get("/").status_code, 200)
        self.assertIn("synthetic", self.client.get("/api/health").json()["mode"])

    def test_each_scenario_emits_signed_receipt(self):
        for case in ("normal", "tampered_nav", "false_fix"):
            with self.subTest(case=case):
                response = self.client.post(f"/api/scenarios/{case}/run")
                self.assertEqual(response.status_code, 200)
                payload = response.json()
                self.assertTrue(payload["verification"]["verified"])
                verification = self.client.post("/api/verify", json={"receipt": payload["receipt"]})
                self.assertTrue(verification.json()["verified"])
                self.assertEqual(payload["evidence"]["navigation"]["source"], "synthetic-fixture")

    def test_unknown_scenario_is_404(self):
        self.assertEqual(self.client.post("/api/scenarios/missing/run").status_code, 404)


if __name__ == "__main__":
    unittest.main()
