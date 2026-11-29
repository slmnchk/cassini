const HAMBURG = [53.539, 9.975];
const GATE_STYLE = {
  CARGO_RELEASE_PERMITTED:   { cls: 'border-emerald-500/60 bg-emerald-950/40', text: 'text-emerald-300', sub: 'All three independent checks passed. Cargo may be released.' },
  SECURITY_HOLD_DISCREPANCY: { cls: 'border-amber-500/60 bg-amber-950/40',   text: 'text-amber-300',   sub: 'Evidence conflicts. Release held for manual review by the dispatcher / customs.' },
  PNT_SPOOF_LOCKED:          { cls: 'border-red-500/70 bg-red-950/50 pulse-red', text: 'text-red-300', sub: 'Navigation data failed authentication. Gateway locked. NIS2 incident record created.' },
};
const SEV_COLOR = { OK: 'text-emerald-400', INFO: 'text-slate-400', ALERT: 'text-amber-400', CRITICAL: 'text-red-400' };
const VERDICT_STYLE = { ALLOW: 'text-emerald-300 border-emerald-600/50', HOLD: 'text-amber-300 border-amber-600/50', DENY: 'text-red-300 border-red-600/50' };

const $ = (id) => document.getElementById(id);
let map, layer, s1Overlay, lastReceipt, currentBerth = 'B4';

function initMap() {
  map = L.map('map', { zoomControl: true, attributionControl: true }).setView(HAMBURG, 14);
  L.tileLayer('https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png', {
    attribution: '&copy; OpenStreetMap &copy; CARTO', subdomains: 'abcd', maxZoom: 19,
  }).addTo(map);
  layer = L.layerGroup().addTo(map);
}

function log(sev, msg) {
  const t = new Date().toISOString().substring(11, 19);
  const row = document.createElement('div');
  row.innerHTML = `<span class="text-slate-600">${t}</span> <span class="${SEV_COLOR[sev] || ''}">[${sev}]</span> <span class="text-slate-300">${escapeHtml(msg)}</span>`;
  $('log').appendChild(row);
  $('log').scrollTop = $('log').scrollHeight;
}

function escapeHtml(s) { return String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c])); }

async function api(path, opts) {
  const r = await fetch(path, opts);
  if (!r.ok) throw new Error(`${r.status} ${r.statusText}`);
  return r.json();
}

async function loadScenarios() {
  const list = await api('/api/scenarios');
  $('scenarioBar').innerHTML = list.map(s => `
    <button class="scn-btn panel rounded-lg px-4 py-3 text-left hover:border-cyan-700 transition" data-id="${s.id}" aria-pressed="false">
      <div class="mono text-[11px] text-slate-500">SCENARIO ${s.label}</div>
      <div class="text-sm text-white font-medium">${escapeHtml(s.title)}</div>
      <div class="text-xs text-slate-500">${escapeHtml(s.vessel)}</div>
    </button>`).join('');
  document.querySelectorAll('.scn-btn').forEach(b => b.addEventListener('click', () => runScenario(b.dataset.id)));
  runScenario(list[0].id);
}

async function runScenario(id) {
  document.querySelectorAll('.scn-btn').forEach(b => b.setAttribute('aria-pressed', b.dataset.id === id));
  log('INFO', `── Scenario ${id} ─────────────────────────────`);
  const data = await api(`/api/scenarios/${id}`);
  render(data);
}

function render({ request, result, receipt, scenario }) {
  currentBerth = request.berth.id;
  // Gate
  const g = GATE_STYLE[result.gate];
  $('gate').className = `panel rounded-lg p-5 transition-all border ${g.cls}`;
  $('gateText').className = `text-xl font-bold mono mt-1 ${g.text}`;
  $('gateText').textContent = result.gate;
  $('gateSub').textContent = g.sub;

  // Vessel
  $('vName').textContent = request.vessel.name;
  $('vMeta').textContent = `IMO ${request.vessel.imo} · ${request.vessel.type}`;
  $('vBerth').textContent = request.berth.name;

  // Checks
  $('checks').innerHTML = result.checks.map(c => `
    <div class="flex items-center justify-between rounded border ${c.passed ? 'border-emerald-700/40' : 'border-rose-700/50'} px-3 py-2">
      <div>
        <div class="text-xs text-white">${escapeHtml(c.name)}</div>
        <div class="text-[11px] mono text-slate-500">${escapeHtml(c.value)}</div>
      </div>
      <span class="mono text-[11px] ${c.passed ? 'text-emerald-300' : 'text-rose-300'}">${c.passed ? 'PASS' : 'FAIL'}</span>
    </div>`).join('') +
    `<div class="text-[10px] mono text-slate-600 mt-1">evidence source: ${request.osnma.source} (OSNMA) · ${request.sar ? request.sar.source : 'n/a'} (SAR)</div>`;

  // Comparison
  const cmp = result.comparison;
  $('compare').innerHTML = [['Naive geofence', cmp.naiveGeofence], ['OSNMA only', cmp.osnmaOnly], ['TrustEnvelope', cmp.trustEnvelope]]
    .map(([n, v]) => `<div class="rounded border px-2 py-2 ${VERDICT_STYLE[v]}"><div class="text-[10px] text-slate-500">${n}</div><div class="mono font-semibold">${v}</div></div>`).join('');

  // Receipt
  lastReceipt = receipt;
  const c = receipt.claims;
  $('receipt').innerHTML = `id ${c.receipt_id.substring(0, 8)}… · ${c.gate}<br>evidence sha256 ${c.evidence_sha256.substring(0, 24)}…<br>sig ${receipt.signature_b64.substring(0, 32)}…`;

  // Map
  layer.clearLayers();
  const claimed = [request.claimedPosition.lat, request.claimedPosition.lon];
  L.circle([request.berth.center.lat, request.berth.center.lon], { radius: request.berth.radiusM, color: '#64748b', weight: 1, dashArray: '3 4', fillOpacity: 0.05 })
    .bindTooltip(request.berth.name, { permanent: true, direction: 'top', className: 'mono' }).addTo(layer);
  L.circleMarker(claimed, { radius: 9, color: '#3b82f6', fillColor: '#3b82f6', fillOpacity: 0.85, weight: 2 })
    .bindPopup(`<b>Claimed (GNSS/AIS)</b><br>${request.vessel.name}<br>${claimed.join(', ')}`).addTo(layer);
  const pts = [claimed];
  if (request.sar && request.sar.position) {
    const sar = [request.sar.position.lat, request.sar.position.lon];
    pts.push(sar);
    L.circleMarker(sar, { radius: 8, color: '#67e8f9', fillColor: '#22d3ee', fillOpacity: 0.9, weight: 2 })
      .bindPopup(`<b>Sentinel-1 SAR hull</b><br>${escapeHtml(request.sar.note)}<br><i>${request.sar.source}</i>`).addTo(layer);
    L.polyline([claimed, sar], { color: '#fb7185', dashArray: '6 6', weight: 2 })
      .bindTooltip(`Δd = ${fmt(result.sarDeltaM)}`, { permanent: true, className: 'mono' }).addTo(layer);
  }
  if (request.anchor && result.reachableRadiusM) {
    L.circle([request.anchor.position.lat, request.anchor.position.lon], { radius: result.reachableRadiusM, color: '#a78bfa', weight: 1, fillOpacity: 0.04 })
      .bindTooltip('kinematic reach envelope').addTo(layer);
  }
  map.flyToBounds(L.latLngBounds(pts).pad(pts.length > 1 ? 0.6 : 0.01), { maxZoom: 16, duration: 0.8 });

  // Log
  result.log.forEach(l => log(l.severity, l.message));
}

function fmt(m) { return m == null ? 'n/a' : (m >= 1000 ? (m / 1000).toFixed(1) + ' km' : Math.round(m) + ' m'); }

async function loadSentinel1() {
  log('INFO', 'Querying Copernicus Data Space Ecosystem (Sentinel Hub Catalog API) for latest Sentinel-1 GRD over Port of Hamburg…');
  $('btnS1').disabled = true;
  try {
    const meta = await api('/api/sentinel1/latest');
    if (!meta.available) {
      log('ALERT', `Sentinel-1 live layer unavailable: ${meta.reason}`);
      $('s1Info').textContent = `Sentinel-1 unavailable: ${meta.reason}`;
      return;
    }
    log('OK', `Sentinel-1 scene ${meta.sceneId} acquired ${meta.datetime} (${meta.orbitState}, ${meta.instrumentMode}) · source ${meta.source}`);
    const [minLon, minLat, maxLon, maxLat] = meta.bbox;
    if (s1Overlay) map.removeLayer(s1Overlay);
    s1Overlay = L.imageOverlay(`/api/sentinel1/port-image.png?t=${Date.now()}`, [[minLat, minLon], [maxLat, maxLon]], { opacity: 0.75 }).addTo(map);
    s1Overlay.on('load', () => log('OK', 'Sentinel-1 VV backscatter overlay rendered (Process API, sigma0, orthorectified).'));
    s1Overlay.on('error', () => log('ALERT', 'Sentinel-1 overlay image could not be fetched.'));
    $('s1Info').innerHTML = `<span class="text-cyan-300">LIVE COPERNICUS</span> · Sentinel-1 ${escapeHtml(meta.sceneId)} · ${escapeHtml(meta.datetime)} · ${meta.scenesInWindow} passes in last ${meta.lookbackDays} days · radar revisit is periodic, not real-time`;
    setBadge(true, meta.datetime);
  } catch (e) {
    log('ALERT', `Sentinel-1 request failed: ${e.message}`);
  } finally {
    $('btnS1').disabled = false;
  }
}

async function berthCheck() {
  log('INFO', `Running live Sentinel-1 radar brightness check around ${currentBerth}…`);
  try {
    const r = await api(`/api/sentinel1/berth-check?berth=${currentBerth}`);
    if (r.source !== 'COPERNICUS_LIVE') { log('ALERT', `Berth check unavailable: ${r.reason}`); return; }
    log(r.hullLikely ? 'OK' : 'ALERT',
      `${currentBerth}: ${r.brightPixels}/${r.validPixels} strong scatterers, max VV ${r.maxVvDb} dB → ${r.hullLikely ? 'metallic hull LIKELY present' : 'no hull-like return'}`);
    log('INFO', `method: ${r.method}`);
    if (r.brightCentroid) {
      L.circleMarker([r.brightCentroid.lat, r.brightCentroid.lon], { radius: 6, color: '#facc15', fillOpacity: 0.8 })
        .bindPopup('Live Sentinel-1 bright-return centroid').addTo(layer);
    }
  } catch (e) { log('ALERT', `Berth check failed: ${e.message}`); }
}

function setBadge(ok, when) {
  $('cdseBadge').className = `px-2 py-1 rounded border ${ok ? 'border-cyan-500/50 text-cyan-300' : 'border-slate-600 text-slate-400'}`;
  $('cdseBadge').textContent = !ok ? 'SENTINEL-1: NOT CONFIGURED' : (when ? `SENTINEL-1: LIVE ${when.substring(0, 16).replace('T', ' ')}` : 'SENTINEL-1: READY');
}

async function verifyReceipt() {
  if (!lastReceipt) return;
  const r = await api('/api/verify', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(lastReceipt) });
  log(r.verified ? 'OK' : 'CRITICAL', `Receipt verification: ${r.reason}`);
}

setInterval(() => { $('clock').textContent = new Date().toISOString().replace('T', ' ').substring(0, 19) + ' UTC'; }, 1000);

(async () => {
  initMap();
  $('btnS1').addEventListener('click', loadSentinel1);
  $('btnBerth').addEventListener('click', berthCheck);
  $('btnVerify').addEventListener('click', verifyReceipt);
  log('INFO', 'TrustEnvelope gateway online. Decision-level prototype; scenario evidence is synthetic.');
  try {
    const h = await api('/api/health');
    setBadge(h.copernicusConfigured);
    if (!h.copernicusConfigured) log('ALERT', 'CDSE credentials missing (.env.local) - live Sentinel-1 layer disabled.');
  } catch (e) { log('ALERT', 'Backend unreachable'); }
  await loadScenarios();
})();
