"use strict";

const $ = (id) => document.getElementById(id);
let selectedScenario = "normal";
let lastResult = null;

function decisionClass(value) { return value === "ALLOW" ? "good" : value === "DENY" ? "bad" : ""; }
function decisionText(elementId, value) {
  const element = $(elementId);
  element.textContent = value || "—";
  element.className = decisionClass(value);
}

function status(indicatorId, labelId, passed, goodText, badText) {
  $(indicatorId).className = `check-indicator ${passed ? "good" : "bad"}`;
  $(indicatorId).textContent = passed ? "✓" : "×";
  $(labelId).textContent = passed ? goodText : badText;
}

function svgNode(name, attrs, textContent = null) {
  const node = document.createElementNS("http://www.w3.org/2000/svg", name);
  Object.entries(attrs).forEach(([key, value]) => node.setAttribute(key, String(value)));
  if (textContent !== null) node.textContent = textContent;
  return node;
}

function drawMap(evidence, policy) {
  const target = $("map-data");
  target.replaceChildren();
  const toX = (x) => ((x + 40) / 200) * 760;
  const toY = (y) => ((120 - y) / 160) * 400;
  const fence = evidence.geofence;
  const x = toX(fence.min_x);
  const y = toY(fence.max_y);
  const width = toX(fence.max_x) - x;
  const height = toY(fence.min_y) - y;
  target.append(svgNode("rect", {x, y, width, height, fill: "#2e795d", "fill-opacity": 0.26,
      stroke: "#66d4a0", "stroke-width": 2, "stroke-dasharray": "9 6", rx: 3}));
  target.append(svgNode("text", {x: x + 15, y: y + 25, fill: "#88e7b6", "font-size": 12,
      "font-weight": 800, "letter-spacing": 1.3}, "AUTHORIZED TERMINAL ZONE"));
  if (evidence.anchor && policy.envelope_radius_m !== null) {
    const pos = evidence.anchor.position;
    const radius = policy.envelope_radius_m;
    target.append(svgNode("ellipse", {cx: toX(pos.x), cy: toY(pos.y), rx: radius / 200 * 760,
        ry: radius / 160 * 400, fill: "#e2ae61", "fill-opacity": 0.18,
        stroke: "#f0b55e", "stroke-width": 2.7, "stroke-dasharray": "8 5"}));
    target.append(svgNode("circle", {cx: toX(pos.x), cy: toY(pos.y), r: 4, fill: "#f0b55e"}));
  }
  if (evidence.independent_position) {
    const p = evidence.independent_position;
    target.append(svgNode("circle", {cx: toX(p.x), cy: toY(p.y), r: 10, fill: "#0c2532", stroke: "#61d3d2", "stroke-width": 2.5}));
    target.append(svgNode("path", {d: `M${toX(p.x) - 14} ${toY(p.y)} h28 M${toX(p.x)} ${toY(p.y) - 14} v28`, stroke: "#61d3d2", "stroke-width": 1.7}));
    target.append(svgNode("text", {x: toX(p.x) + 17, y: toY(p.y) - 13, fill: "#86e9e5", "font-size": 11}, "INDEPENDENT"));
  }
  const p = evidence.reported_position;
  target.append(svgNode("circle", {cx: toX(p.x), cy: toY(p.y), r: 14, fill: "#79adff", "fill-opacity": 0.16, stroke: "#78b3ff", "stroke-width": 2}));
  target.append(svgNode("circle", {cx: toX(p.x), cy: toY(p.y), r: 5, fill: "#93c3ff"}));
  target.append(svgNode("text", {x: toX(p.x) + 18, y: toY(p.y) + 24, fill: "#a7cdfa", "font-size": 11}, "REPORTED GNSS FIX"));
  $("map-state").textContent = policy.envelope_entirely_inside_geofence ? "CONTAINED" : "NOT CONTAINED";
}

function showResult(data) {
  lastResult = data;
  const p = data.policy;
  const evidence = data.evidence;
  decisionText("decision", p.decision);
  decisionText("baseline", p.baseline_geofence);
  decisionText("osnma-only", p.osnma_only);
  decisionText("trustenvelope", p.decision);
  $("verdict-icon").textContent = p.decision === "ALLOW" ? "✓" : "×";
  $("verdict-icon").className = `verdict-icon ${decisionClass(p.decision)}`;
  $("verdict-reason").textContent = p.reasons.join(" · ").replaceAll("_", " ");
  $("evaluation-time").textContent = "POLICY / " + evidence.policy_id;
  const navOk = p.nav_state === "AUTHENTICATED";
  const independentOk = p.independent_discrepancy_m !== null &&
      p.independent_discrepancy_m <= evidence.position_tolerance_m + evidence.independent_error_bound_m;
  status("check-nav", "nav-state", navOk, "AUTHENTICATED*", p.nav_state);
  status("check-independent", "independent-state", independentOk, "CONSISTENT", "CONFLICT / MISSING");
  status("check-envelope", "envelope-state", p.envelope_entirely_inside_geofence, "CONTAINED", "NOT CONTAINED");
  status("check-signature", "signature-state", data.verification.verified, "SIGNATURE VALID", "SIGNATURE INVALID");
  $("nav-source").textContent = `SOURCE / ${p.evidence_source.toUpperCase()} (*SIMULATED)`;
  $("radius").textContent = p.envelope_radius_m === null ? "—" : `${p.envelope_radius_m.toFixed(1)} m`;
  $("discrepancy").textContent = p.independent_discrepancy_m === null ? "—" : `${p.independent_discrepancy_m.toFixed(1)} m`;
  $("containment").textContent = p.envelope_entirely_inside_geofence ? "INSIDE" : "OVERLAP";
  $("comparison-note").textContent = data.scenario.id === "false_fix"
      ? "Critical difference: the naive and OSNMA-only gates ALLOW. TrustEnvelope DENIES because the independent observation and reachable region contradict the reported location."
      : data.scenario.id === "tampered_nav"
      ? "OSNMA-related evidence allows the policy to block a tampered-message scenario that a naive geofence would accept."
      : "All three gates agree: the independently corroborated position and reachable region satisfy this transaction policy.";
  drawMap(evidence, p);
  $("receipt-json").textContent = JSON.stringify(data.receipt, null, 2);
  $("receipt-status").textContent = "Signed with local development key. Validity: 5 minutes. This proves recorded claims are unchanged, not that sensor readings reflect physical truth.";
  $("receipt-status").className = "receipt-status verified";
}

async function runScenario() {
  const button = $("run-button");
  button.disabled = true;
  try {
    const response = await fetch(`/api/scenarios/${selectedScenario}/run`, {method: "POST"});
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    showResult(await response.json());
  } catch (error) {
    $("receipt-status").textContent = `Request failed: ${error.message}. Check that the FastAPI server is running.`;
    $("receipt-status").className = "receipt-status unverified";
  } finally {
    button.disabled = false;
  }
}

document.querySelectorAll(".scenario").forEach((button) => {
  button.addEventListener("click", () => {
    selectedScenario = button.dataset.scenario;
    document.querySelectorAll(".scenario").forEach((s) => s.classList.toggle("is-selected", s === button));
  });
});
$("run-button").addEventListener("click", runScenario);
$("verify-button").addEventListener("click", async () => {
  if (!lastResult) return;
  try {
    const response = await fetch("/api/verify", {method: "POST", headers: {"Content-Type": "application/json"},
      body: JSON.stringify({receipt: lastResult.receipt})});
    const result = await response.json();
    $("receipt-status").textContent = result.verified
      ? "RECEIPT VERIFIER: Ed25519 signature and expiry valid. Underlying sensor truth not guaranteed."
      : `RECEIPT VERIFIER: ${result.reason}`;
    $("receipt-status").className = `receipt-status ${result.verified ? "verified" : "unverified"}`;
  } catch (error) { $("receipt-status").textContent = `Verification failed: ${error.message}`; }
});
$("copy-button").addEventListener("click", async () => {
  if (!lastResult) return;
  try {
    await navigator.clipboard.writeText(JSON.stringify(lastResult.receipt, null, 2));
    $("receipt-status").textContent = "Copied signed receipt JSON to clipboard.";
  } catch (error) { $("receipt-status").textContent = `Clipboard unavailable: ${error.message}`; }
});
runScenario();
