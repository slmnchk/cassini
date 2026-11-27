# CASSINI Hackathon: Core Platforms, Tools, and Data Resources

---

### 1. Direct Links and Resource Names

* **Copernicus Data Space Ecosystem (CDSE) & Browser:** [dataspace.copernicus.eu](https://dataspace.copernicus.eu/)
* **Sentinel Hub Requests Builder:** [requests.sentinel-hub.com](https://requests.sentinel-hub.com/)
* **APEx Algorithm Catalogue (ESA):** [algorithm-catalogue.apex.esa.int](https://algorithm-catalogue.apex.esa.int/?benchmarkStatus=healthy&platforms=CDSE+openEO+Federation+processing+backend)
* **openEO Web Editor:** [editor.openeo.org](https://editor.openeo.org/)
* **openEO AI Agent:** [chat.openeo.vito.be](https://chat.openeo.vito.be/)
* **FlyPix AI:** [flypix.ai](https://flypix.ai/)
* **Kinéis Satellite IoT:** [kineis.com](https://www.kineis.com/en/spatial-iot-connectivity/)
* **AllThingsTalk (IoT Cloud):** [allthingstalk.com](https://allthingstalk.com/)
* **Galileo / EUSPA Services:** [usegalileo.eu](https://www.usegalileo.eu/EN/inner.html) & [gsc-europa.eu](https://www.gsc-europa.eu/electronic-library/programme-reference-documents)
* **GNSS Raw Measurements Database:** [gsa.europa.eu/task-force-raw-measurements-members](https://www.gsa.europa.eu/task-force-raw-measurements-members)
* **CASSINI Hackathons GitHub Repository:** [github.com/cassinihackathons](https://github.com/cassinihackathons)
* **European Power Plant Database (JRC):** [visitors-centre.jrc.ec.europa.eu/.../power-plant-database](https://visitors-centre.jrc.ec.europa.eu/en/media/tools/how-power-generated-europe-check-out-our-power-plant-database)
* **EO Thematic Dashboards:** [eodashboard.org](https://eodashboard.org/) ([Water/Oceans](https://eodashboard.org/oceans), [Agriculture](https://eodashboard.org/agriculture), [Atmosphere](https://eodashboard.org/atmosphere), [Economy](https://eodashboard.org/economy))
* **CASSINI Official Playbooks:** [Participant Playbook (PDF)](https://www.cassini.eu/hackathons/sites/default/files/2026-10/Participant%20Playbook_12th%20CASSINI%20Hackathon.pdf) & [Business Design Playbook (PDF)](https://www.cassini.eu/hackathons/sites/default/files/2024-11/Business%20Design%20Playbook_update.pdf)

---

### 2. Capabilities and Highlights

* **Copernicus Data Space Ecosystem (CDSE) & Browser**
  * The primary cloud repository for Sentinel-1 (SAR radar), Sentinel-2 (multispectral optical), Sentinel-3, and Sentinel-5P imagery.
  * Features the interactive **Copernicus Browser** for rapid scene discovery, a pre-configured cloud **Jupyter Lab** environment, and **10,000 free processing credits** allocated per registered account.
* **Sentinel Hub Requests Builder**
  * An interactive web GUI designed for instant REST API query design.
  * Allows users to draw polygons on an interactive map, configure cloud-filtering parameters, select custom spectral formulas (**Evalscripts** in JavaScript such as NDVI, NDWI, or moisture indices), and auto-generate code snippets for Python, cURL, and Postman.
* **APEx Algorithm Catalogue (ESA)**
  * A curated catalog hosting over 80 pre-validated, operational Earth Observation algorithms developed by ESA and institutional research partners.
  * Includes out-of-the-box models for **soil moisture estimation (`sentinel1_soil_moisture`)**, flood and burn scar mapping, boundary delineation, crop classification, solar farm mapping, and SAR interferometric coherence analysis without needing to train custom neural networks.
* **openEO Web Editor**
  * A standardized platform designed to execute complex **Data Cube** workflows across distributed cloud engines.
  * Enables parallel processing, cloud-masking, index calculations, and intermediate layer exporting (GeoTIFF, NetCDF) directly on backend servers without downloading raw satellite rasters.
* **openEO AI Agent**
  * A specialized conversational assistant tailored for geospatial pipelines.
  * Translates natural language prompts (e.g., *"generate a flood extent map comparing pre- and post-disaster dates"*) into functional openEO Python workflows and visual process graphs.
* **FlyPix AI**
  * A low-code / no-code geospatial computer vision platform for satellite, aerial, and drone imagery.
  * Highlights include an automated **Change Detection** module (pinpointing differences between two temporal scenes like floods or structural damage), rapid object detection via the *Find Similar* tool, the GeoSense AI assistant, and direct GeoJSON/map exports alongside a Python SDK.
* **Kinéis Satellite IoT**
  * A low-power, direct-to-satellite IoT connectivity framework operating over a constellation of 25 dedicated nanosatellites.
  * Enables small telemetry payloads (16-byte messages) to be transmitted from hardware sensors located in remote, offshore, or disaster-stricken areas lacking cellular (GSM/LTE) coverage.
* **AllThingsTalk (IoT Cloud)**
  * An IoT cloud interface serving as the digital twin backend for Kinéis hardware kits.
  * Automates device provisioning, packet decoding, real-time telemetry logging, and visualization for connected sensor networks.
* **Galileo / EUSPA Services**
  * Official specifications and documentation for EU GNSS capabilities.
  * Covers **Galileo OSNMA** (cryptographic signal authentication protecting infrastructure against spoofing) and **Galileo HAS** (free, satellite-broadcast decimeter positioning accuracy under 20 cm without local RTK base stations).
* **GNSS Raw Measurements Database**
  * A repository containing raw multi-frequency GNSS pseudorange and carrier phase logs collected on Android smartphones.
  * Useful for prototyping and evaluating interference, jamming, and spoofing mitigation algorithms.
* **CASSINI Hackathons GitHub Repository**
  * An open-source archive of past hackathon-winning solutions.
  * Provides proven architectural patterns, data parsers, Leaflet/Mapbox dashboard templates, and integration scripts.
* **European Power Plant Database (JRC)**
  * A spatial dataset compiled by the Joint Research Centre detailing generation assets across Europe.
  * Provides precise geographic coordinates and operational attributes of critical power infrastructure for resilience and risk assessment models.
* **EO Thematic Dashboards**
  * Pre-aggregated, analysis-ready datasets and indicator trackers provided by ESA, NASA, and JAXA.
  * Includes validated baseline data across hydrology, marine environments, agriculture, and atmospheric emissions.
* **CASSINI Playbooks**
  * Methodological guides covering competition rules, jury evaluation balance (33% Relevance / 33% Business / 33% Team), Problem-Solution Fit validation frameworks, and structures for the mandatory 3-minute pitch.
