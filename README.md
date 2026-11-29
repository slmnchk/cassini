# TrustEnvelope: PNT Firewall for Automated Ports

**12th CASSINI Hackathon · Challenge 1: Cybersecurity for space-based strategic enablers · Hub Darmstadt**

TrustEnvelope is a decision-level **Positioning, Navigation & Timing (PNT) firewall** that sits in front of a port's Terminal Operating System (TOS) / Port Community System (PCS). Before cargo is released to a vessel, it cross-checks the vessel's claimed GNSS/AIS position against two independent European space assets:

| Layer | EU space asset | Question it answers |
|---|---|---|
| Cryptographic signal layer | **Galileo OSNMA** | Was the navigation message really broadcast by Galileo, or by a terrestrial spoofer? |
| Physical observation layer | **Copernicus Sentinel-1 SAR** | Is there actually a metallic hull at the claimed berth, independent of the ship's transponder? |
| Kinematic layer | (policy) | Could the vessel physically have reached the claimed position since its last trusted fix? |

Gate states: `CARGO_RELEASE_PERMITTED` · `SECURITY_HOLD_DISCREPANCY` · `PNT_SPOOF_LOCKED`. The engine is fail-closed: cargo is released only when every check passes.

## What is real and what is simulated

| Component | Status |
|---|---|
| Copernicus Sentinel-1 GRD: latest acquisition over the Port of Hamburg (Catalog API) | **Real, live** via Copernicus Data Space Ecosystem |
| Sentinel-1 VV backscatter overlay on the map (Process API, σ⁰, orthorectified) | **Real, live** |
| Radar at berth (bright returns with ≥3 open-water neighbours in a 300 m box) | **Real data, experimental**: at 10 m resolution it cannot yet separate a moored hull from the quay, so it is shown as evidence, not a verdict |
| Vessel names, IMOs, claimed positions, scenario SAR detections | **Synthetic fixtures** |
| Galileo OSNMA statuses | **Synthetic fixtures**: no live I/NAV verification in this build |
| Ed25519 decision receipts | Real cryptography, **development key** (not hardware-attested) |

This is **not** an over-the-air spoofing tool and makes no claim of RF-level detection. Sentinel-1 revisits Hamburg every 1–3 days, so SAR is used as periodic physical corroboration, not real-time tracking.

## Scenarios

| | Vessel | OSNMA | SAR Δd | Naive geofence | OSNMA only | **TrustEnvelope** |
|---|---|---|---|---|---|---|
| A | MV Nordic Star | AUTHENTICATED | 18 m | ALLOW | ALLOW | **PERMITTED** |
| B | MV Baltic Rogue | INCONCLUSIVE | 7.8 km | ALLOW | HOLD | **SECURITY HOLD** |
| C | MV Phantom Tide | TAMPERED_OR_ABSENT | 480 m | ALLOW | DENY | **PNT SPOOF LOCKED** |
| D | MV Silent Meridian | AUTHENTICATED | 1.2 km | ALLOW | **ALLOW** | **SECURITY HOLD** |

Scenario D shows why both layers are needed. The Galileo signal is authentic, but the reported fix is false, and only the physical Copernicus observation catches it.

## Run

### Docker Compose (recommended)

```bash
# optional, enables live Copernicus: .env.local with CDSE_CLIENT_ID=... / CDSE_CLIENT_SECRET=...
docker compose up -d --build
# open http://localhost:8080   (healthcheck: /api/health)
docker compose logs -f
docker compose down
```

`.env.local` is passed in via `env_file` and is never baked into the image. `./.runtime` is mounted as a volume, so the Sentinel-1 cache and the Ed25519 dev key survive container restarts and the demo keeps working offline.

### Local (Maven)

Requirements: JDK 21+, Maven (or IntelliJ IDEA's bundled Maven).

```bash
# optional, enables live Copernicus: create .env.local in the project root (never commit it)
# CDSE_CLIENT_ID=...
# CDSE_CLIENT_SECRET=...
mvn spring-boot:run
# open http://localhost:8080
mvn test
```

CDSE credentials: register at dataspace.copernicus.eu → Sentinel Hub dashboard → User settings → OAuth clients → Create.
Without credentials the app still runs; only the live Sentinel-1 layer is disabled. Successful live results are cached in `.runtime/` for offline demos.

## REST API (TOS / PCS integration)

Interactive OpenAPI docs: http://localhost:8080/swagger-ui.html


| Method | Path | Purpose |
|---|---|---|
| GET | `/api/scenarios` | List demo scenarios |
| GET | `/api/scenarios/{id}` | Scenario evidence + evaluation + signed receipt |
| POST | `/api/evaluate` | Evaluate an arbitrary cargo-release request (`EvaluationRequest` JSON) |
| GET | `/api/berths` | Berth registry |
| GET | `/api/sentinel1/latest` | Latest real Sentinel-1 scene over the port |
| GET | `/api/sentinel1/port-image.png` | Real VV backscatter overlay |
| GET | `/api/sentinel1/berth-check?berth=B4` | Real radar brightness check at a berth |
| GET | `/api/public-key` · POST `/api/verify` | Ed25519 receipt verification (NIS2 audit trail) |

## Architecture

Single Spring Boot 3 / Java 21 service, no database, no external services required for the scenario demo.

- `policy/PolicyEngine`: fail-closed decision rules and baseline comparison
- `scenario/ScenarioRepository`: synthetic A–D fixtures
- `copernicus/CdseClient`, `Sentinel1Service`: OAuth2 client-credentials + Sentinel Hub Catalog/Process APIs on CDSE
- `receipt/ReceiptService`: Ed25519-signed, expiring decision receipts (JDK crypto, no extra libs)
- `static/`: Tailwind + Leaflet (CARTO Dark Matter) operator dashboard

## Business model (summary)

- **Buyer:** port authority / terminal operator (NIS2 "essential entity", transport sector)
- **User:** terminal dispatcher, customs officer
- B2B SaaS per terminal + per-API-call tier for PCS vendors; the signed receipts serve as evidence for NIS2 incident reporting.

## Next milestones

1. Real OSNMA evidence: run [OSNMAlib](https://github.com/Algafix/OSNMA) on recorded Galileo I/NAV with the official GSC public key and Merkle root; emit `AUTHENTICATED/FAILED/UNAVAILABLE` from a trusted receiver adapter.
2. Replace the threshold detector with a CFAR ship detector (or an APEx/openEO ship-detection service) and berth water-polygons.
3. Fuse with AIS feeds to flag dark-fleet behaviour automatically.
