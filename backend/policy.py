"""Fail-closed, action-specific security policy for the cargo-release demo."""

from .geometry import circle_entirely_inside_rectangle, distance, envelope_radius, inside_rectangle
from .models import DecisionState, NavState, ObservationBundle, PolicyResult


def evaluate(bundle: ObservationBundle) -> PolicyResult:
    reported_inside = inside_rectangle(bundle.reported_position, bundle.geofence)
    baseline = DecisionState.ALLOW if reported_inside else DecisionState.DENY
    osnma_only = (
        DecisionState.ALLOW
        if reported_inside and bundle.navigation.state == NavState.AUTHENTICATED
        else DecisionState.DENY
    )

    reasons: list[str] = []
    if bundle.navigation.state != NavState.AUTHENTICATED:
        reasons.append("NAVIGATION_DATA_NOT_AUTHENTICATED")
    if not reported_inside:
        reasons.append("REPORTED_POSITION_OUTSIDE_AUTHORIZED_ZONE")

    discrepancy = None
    if bundle.independent_position is None:
        reasons.append("INDEPENDENT_CORROBORATION_MISSING")
    else:
        discrepancy = distance(bundle.reported_position, bundle.independent_position)
        tolerance = bundle.position_tolerance_m + bundle.independent_error_bound_m
        if discrepancy > tolerance:
            reasons.append("INDEPENDENT_POSITION_CONFLICT")

    radius = None
    envelope_inside = False
    if bundle.anchor is None:
        reasons.append("TRUSTED_MOTION_ANCHOR_MISSING")
    else:
        radius = envelope_radius(bundle.anchor)
        envelope_inside = circle_entirely_inside_rectangle(
            bundle.anchor.position, radius, bundle.geofence
        )
        if not envelope_inside:
            reasons.append("REACHABLE_REGION_NOT_CONTAINED")

    if not reasons:
        reasons.append("ALL_POLICY_REQUIREMENTS_MET")
    decision = DecisionState.ALLOW if len(reasons) == 1 and reasons[0] == "ALL_POLICY_REQUIREMENTS_MET" else DecisionState.DENY

    return PolicyResult(
        decision=decision,
        reasons=reasons,
        baseline_geofence=baseline,
        osnma_only=osnma_only,
        reported_inside_geofence=reported_inside,
        envelope_entirely_inside_geofence=envelope_inside,
        envelope_radius_m=round(radius, 2) if radius is not None else None,
        independent_discrepancy_m=round(discrepancy, 2) if discrepancy is not None else None,
        nav_state=bundle.navigation.state,
        evidence_source=bundle.navigation.source,
    )
