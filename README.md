# TrustEnvelope - CASSINI Hackathon MVP

**Challenge 1: Cybersecurity for space-based strategic enablers**

TrustEnvelope is a local, runnable prototype of a **decision-level positioning, navigation and timing (PNT) firewall**. It combines navigation-message authentication status, an independent position observation, and a conservative reachable-position envelope to decide whether a simulated port cargo-release operation should proceed.

The three built-in scenarios are **synthetic demonstrations**. The project currently **does not** cryptographically verify live or recorded Galileo I/NAV messages. That integration is a separate work item, and the UI labels all scenario authentication statuses accordingly. Never describe scenario C as an over-the-air spoofing exploit.

## Quick start

From the `trustenvelope` directory:

```bash
python3 -m pip install -r requirements.txt
python3 -m uvicorn backend.api:app --reload --host 127.0.0.1 --port 8000
```

Visit **http://127.0.0.1:8000**. The UI and API are served by one process, with no frontend build step or paid APIs.

Run the tests:

```bash
python3 -m unittest discover -s tests -v
```

Optional: save a signed receipt in the UI and test its signature via the **Verify receipt** button. The prototype stores a **development signing key** in `.runtime/`; this key is not trusted production hardware, and the file must never be committed.

An additional standalone verifier is available at `scripts/verify_receipt.py`. Copy the receipt JSON into `receipt.json`, retrieve the public key from `GET /api/public-key`, and run:

```bash
python3 scripts/verify_receipt.py --receipt receipt.json --public-key YOUR_BASE64_KEY
```

## System behavior

| Scenario | Naive geofence | OSNMA-only gate | TrustEnvelope |
|---|---|---|---|
| Normal arrival | ALLOW | ALLOW | ALLOW |
| Modified navigation message | ALLOW | DENY | DENY |
| Authentic messages but misleading reported fix | ALLOW | ALLOW | DENY |

All three are deterministic fixtures; these results are not empirical field-test performance rates.

## Core policy

The demo protects `RELEASE_CARGO` using an axis-aligned rectangular terminal geofence measured in **local metres**, not latitude/longitude. It requires:

1. Authenticated Galileo navigation-message **status** from an identified evidence source.
2. An independent observed position within a configured tolerance of the reported position.
3. A recently corroborated motion anchor with a conservative reachable region **entirely inside** the permitted geofence.

The demonstration model uses a reachable circle with radius

`r = initial_uncertainty_m + initial_speed_bound_mps * elapsed_s + 0.5 * max_acceleration_mps2 * elapsed_s**2`.

This is a conservative *illustrative* motion bound, not a GNSS-derived certified integrity protection level.

In production, evidence statuses must be created by trusted upstream receiver/sensor adapters - not passed as arbitrary client JSON. The demo is deliberately simple so the team can scrutinize each policy decision.

## Architecture

- `backend/scenarios.py`: deterministic A/B/C input fixtures.
- `backend/geometry.py`: geofence and reachability calculations.
- `backend/policy.py`: action-gating decision engine.
- `backend/receipts.py`: cryptographic signing and verification of decision records.
- `backend/api.py`: FastAPI endpoints and static UI serving.
- `frontend/`: dependency-free operator dashboard.
- `tests/`: scenario and receipt tests.

## Next engineering milestone - real OSNMA evidence

1. Obtain a known-valid recorded Galileo I/NAV input and trusted key material using [official GSC guidance](https://www.gsc-europa.eu/galileo/services/galileo-open-service-navigation-message-authentication-osnma).
2. Run [Algafix OSNMAlib](https://github.com/Algafix/OSNMA) on the recorded file or Galmon-derived source and **inspect the actual result**.
3. Add a trusted OSNMA-adapter process that emits `AUTHENTICATED`, `FAILED`, or `UNAVAILABLE`, together with timestamps, receiver provenance, and evidence digests. Do not relabel synthetic fixtures as real.
4. Add tests with both official successful and unsuccessful authentication vectors. Keep recorded results separate from simulated position-deception cases.

For the event's schedule and pitch claims, refer to the previously saved TrustEnvelope decision dossier.
