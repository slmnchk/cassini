const HAMBURG = [53.539, 9.975];
const GATE = {
  CARGO_RELEASE_PERMITTED:   { cls: 'ok',   label: 'Release permitted', sub: 'All independent checks agree.' },
  SECURITY_HOLD_DISCREPANCY: { cls: 'hold', label: 'Security hold',     sub: 'Evidence conflicts. Manual review by dispatcher or customs.' },
  PNT_SPOOF_LOCKED:          { cls: 'deny', label: 'Spoofing lock',     sub: 'Navigation data failed authentication. Release blocked, incident recorded.' },
};

const $ = (id) => document.getElementById(id);
let map, layer, s1Overlay, s1Meta, lastReceipt, currentBerth = 'B4';

const esc = (s) => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
const fmt = (m) => m == null ? 'n/a' : (m >= 1000 ? (m / 1000).toFixed(1) + ' km' : Math.round(m) + ' m');

async function api(path, opts) {
  const r = await fetch(path, opts);
  if (!r.ok) throw new Error(`${r.status} ${r.statusText}`);
  return r.json();
}

function log(sev, msg) {
  const li = document.createElement('li');
  li.className = sev;
  li.textContent = msg;
  $('log').appendChild(li);
}

function initMap() {
  map = L.map('map', { zoomControl: false }).setView(HAMBURG, 14);
  L.control.zoom({ position: 'bottomright' }).addTo(map);
  // Esri World Imagery: no API key required
  L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}', {
    attribution: 'Imagery &copy; Esri · Radar: Copernicus Sentinel-1 (ESA/EU)', maxZoom: 18,
  }).addTo(map);
  layer = L.layerGroup().addTo(map);
}

async function loadScenarios() {
  const list = await api('/api/scenarios');
  $('tabs').innerHTML = list.map(s => `
    <button role="tab" data-id="${s.id}" aria-selected="false" title="${esc(s.title)}">
      <b>${esc(s.label)}</b><span>${esc(s.vessel)}</span>
    </button>`).join('');
  $('tabs').querySelectorAll('button').forEach(b => b.addEventListener('click', () => runScenario(b.dataset.id)));
  runScenario(list[0].id);
}

async function runScenario(id) {
  $('tabs').querySelectorAll('button').forEach(b => b.setAttribute('aria-selected', b.dataset.id === id));
  render(await api(`/api/scenarios/${id}`));
}

function render({ request, result, receipt }) {
  currentBerth = request.berth.id;

  const g = GATE[result.gate];
  $('verdict').className = `verdict ${g.cls}`;
  $('gateText').textContent = g.label;
  $('gateSub').textContent = g.sub;

  $('vName').textContent = request.vessel.name;
  $('vMeta').textContent = `IMO ${request.vessel.imo} · ${request.vessel.type}`;
  $('vBerth').textContent = request.berth.name;

  $('checks').innerHTML = result.checks.map(c => `
    <li><div>${esc(c.name)}<div class="v">${esc(c.value)}</div></div>
    <span class="st ${c.passed ? 'pass' : 'fail'}">${c.passed ? 'Pass' : 'Fail'}</span></li>`).join('');

  const cmp = result.comparison;
  $('compare').innerHTML = [['Geofence only', cmp.naiveGeofence], ['Galileo OSNMA only', cmp.osnmaOnly], ['TrustEnvelope', cmp.trustEnvelope, true]]
    .map(([n, v, me]) => `<tr class="${me ? 'me' : ''}"><td>${n}</td><td class="${v}">${v}</td></tr>`).join('');

  lastReceipt = receipt;
  const c = receipt.claims;
  $('receipt').textContent = `${c.receipt_id.substring(0, 8)} · sha256 ${c.evidence_sha256.substring(0, 16)}… · sig ${receipt.signature_b64.substring(0, 20)}…`;
  $('verifyOut').textContent = '';

  $('log').innerHTML = '';
  result.log.forEach(l => log(l.severity, l.message));

  drawScenario(request, result);
}

function drawScenario(request, result) {
  layer.clearLayers();
  const claimed = [request.claimedPosition.lat, request.claimedPosition.lon];
  L.circle([request.berth.center.lat, request.berth.center.lon], { radius: request.berth.radiusM, color: '#fff', weight: 1.5, dashArray: '4 4', fillOpacity: 0.06 })
    .bindTooltip(request.berth.name, { permanent: true, direction: 'top', className: 'lbl' }).addTo(layer);
  L.circleMarker(claimed, { radius: 8, color: '#fff', weight: 2, fillColor: '#2b62d9', fillOpacity: 1 })
    .bindPopup(`<b>Claimed GNSS/AIS position</b><br>${esc(request.vessel.name)}`).addTo(layer);
  const pts = [claimed];
  if (request.sar && request.sar.position) {
    const sar = [request.sar.position.lat, request.sar.position.lon];
    pts.push(sar);
    L.polyline([claimed, sar], { color: '#fff', dashArray: '6 6', weight: 2 })
      .bindTooltip(`Δ ${fmt(result.sarDeltaM)}`, { permanent: result.sarDeltaM > 100, direction: 'center', className: 'lbl' }).addTo(layer);
    L.circleMarker(sar, { radius: 7, color: '#17191c', weight: 2.5, fillColor: '#fff', fillOpacity: 1 })
      .bindPopup(`<b>SAR detection (scenario, synthetic)</b><br>${esc(request.sar.note)}`).addTo(layer);
  }
  if (request.anchor && result.reachableRadiusM) {
    L.circle([request.anchor.position.lat, request.anchor.position.lon], { radius: result.reachableRadiusM, color: '#fff', weight: 1, opacity: .6, fill: false })
      .bindTooltip('Reachable since last trusted fix').addTo(layer);
  }
  map.flyToBounds(L.latLngBounds(pts).pad(pts.length > 1 ? 0.6 : 0.01), { maxZoom: 16, duration: 0.8 });
}

async function loadSentinel1() {
  try {
    s1Meta = await api('/api/sentinel1/latest');
    if (!s1Meta.available) { $('s1Status').textContent = 'Sentinel-1: unavailable'; return; }
    const [minLon, minLat, maxLon, maxLat] = s1Meta.bbox;
    s1Overlay = L.imageOverlay('/api/sentinel1/port-image.png', [[minLat, minLon], [maxLat, maxLon]], { opacity: 0.6 });
    if ($('tglS1').checked) s1Overlay.addTo(map);
    const when = s1Meta.datetime.substring(0, 16).replace('T', ' ');
    const sat = String(s1Meta.platform).replace('sentinel-', 'Sentinel-').toUpperCase().replace('SENTINEL', 'Sentinel');
    $('s1Status').innerHTML = `<b>${esc(sat)}</b> pass ${esc(when)} UTC · ${s1Meta.scenesInWindow} passes in ${s1Meta.lookbackDays} days`;
    $('s1Status').title = s1Meta.sceneId;
  } catch (e) {
    $('s1Status').textContent = 'Sentinel-1: unavailable';
  }
}

async function berthCheck() {
  const btn = $('btnBerth');
  btn.disabled = true;
  try {
    const r = await api(`/api/sentinel1/berth-check?berth=${currentBerth}`);
    if (!r.brightPixels && r.brightPixels !== 0) { log('ALERT', `Radar at ${currentBerth}: unavailable (${r.reason || 'no data'})`); }
    else {
      const msg = `Radar at ${currentBerth} (Sentinel-1, 300 m box): ${r.brightPixels} strong returns, ${r.waterPixels ?? '?'} water px, ${r.brightOnWater ?? '?'} bright-on-water px. Experimental, cannot separate hull from quay at 10 m.`;
      log('INFO', msg);
      L.popup().setLatLng(map.getCenter()).setContent(`<b>Radar at ${esc(currentBerth)}</b> <i>experimental</i><br>
        Strong returns: ${r.brightPixels}<br>Water pixels: ${r.waterPixels ?? '–'}<br>Bright object on water: ${r.brightOnWater ?? '–'}<br>
        <span style="color:#6c7077">Max VV ${r.maxVvDb} dB · ${esc(r.source)}</span>`).openOn(map);
    }
  } catch (e) { log('ALERT', `Radar check failed: ${e.message}`); }
  finally { btn.disabled = false; }
}

async function verify(receipt, label) {
  const r = await api('/api/verify', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(receipt) });
  $('verifyOut').innerHTML = `<span class="${r.verified ? 'pass' : 'fail'}">${r.verified ? 'Valid' : 'Invalid'}</span> · ${esc(label)}: ${esc(r.reason)}`;
}

function tamper() {
  if (!lastReceipt) return;
  const forged = JSON.parse(JSON.stringify(lastReceipt));
  forged.claims.gate = forged.claims.gate === 'CARGO_RELEASE_PERMITTED' ? 'PNT_SPOOF_LOCKED' : 'CARGO_RELEASE_PERMITTED';
  verify(forged, `gate changed to ${forged.claims.gate}`);
}

(async () => {
  initMap();
  $('tglS1').addEventListener('change', e => { if (s1Overlay) e.target.checked ? s1Overlay.addTo(map) : map.removeLayer(s1Overlay); });
  $('btnBerth').addEventListener('click', berthCheck);
  $('btnVerify').addEventListener('click', () => lastReceipt && verify(lastReceipt, 'original receipt'));
  $('btnTamper').addEventListener('click', tamper);
  loadSentinel1();
  await loadScenarios();
})();
