"""Three deliberately synthetic, reproducible threat scenarios."""

from copy import deepcopy

from .models import ObservationBundle


GEOFENCE = {"min_x": 0, "max_x": 100, "min_y": 0, "max_y": 80}

SCENARIOS = {
    "normal": {
        "title": "01 / Legitimate arrival",
        "summary": "Authenticated navigation-message fixture; independent location consistent; whole reachable region inside the terminal.",
        "adversarial": False,
        "evidence": {
            "asset_id": "TRUCK-042", "operation": "RELEASE_CARGO",
            "reported_position": {"x": 45, "y": 40},
            "independent_position": {"x": 46, "y": 40},
            "independent_sensor_name": "Synthetic gate proximity sensor",
            "independent_error_bound_m": 2,
            "navigation": {"state": "AUTHENTICATED", "source": "synthetic-fixture", "detail": "Fixture simulates a successful OSNMA I/NAV verification."},
            "anchor": {"position": {"x": 45, "y": 40}, "age_seconds": 4, "initial_uncertainty_m": 3,
                       "initial_speed_bound_mps": 2, "max_acceleration_mps2": 0},
            "geofence": GEOFENCE, "position_tolerance_m": 5,
        },
    },
    "tampered_nav": {
        "title": "02 / Navigation data altered",
        "summary": "Navigation-message authentication fixture fails while the reported coordinate still appears inside the authorized zone.",
        "adversarial": True,
        "evidence": {
            "asset_id": "TRUCK-042", "operation": "RELEASE_CARGO",
            "reported_position": {"x": 45, "y": 40},
            "independent_position": {"x": 46, "y": 40},
            "independent_sensor_name": "Synthetic gate proximity sensor",
            "independent_error_bound_m": 2,
            "navigation": {"state": "FAILED", "source": "synthetic-fixture", "detail": "Fixture simulates a changed authenticated Galileo I/NAV page."},
            "anchor": {"position": {"x": 45, "y": 40}, "age_seconds": 4, "initial_uncertainty_m": 3,
                       "initial_speed_bound_mps": 2, "max_acceleration_mps2": 0},
            "geofence": GEOFENCE, "position_tolerance_m": 5,
        },
    },
    "false_fix": {
        "title": "03 / Authentic messages, deceptive position",
        "summary": "Navigation-message authentication is successful in the fixture, but a misleading reported coordinate conflicts with independent position evidence.",
        "adversarial": True,
        "evidence": {
            "asset_id": "TRUCK-042", "operation": "RELEASE_CARGO",
            "reported_position": {"x": 50, "y": 40},
            "independent_position": {"x": 112, "y": 39},
            "independent_sensor_name": "Synthetic gate proximity sensor",
            "independent_error_bound_m": 2,
            "navigation": {"state": "AUTHENTICATED", "source": "synthetic-fixture", "detail": "Fixture models valid authenticated I/NAV despite an inconsistent PVT observation."},
            "anchor": {"position": {"x": 110, "y": 40}, "age_seconds": 3, "initial_uncertainty_m": 5,
                       "initial_speed_bound_mps": 3, "max_acceleration_mps2": 0},
            "geofence": GEOFENCE, "position_tolerance_m": 5,
        },
    },
}


def list_scenarios() -> list[dict]:
    return [dict(id=k, title=v["title"], summary=v["summary"], adversarial=v["adversarial"])
            for k, v in SCENARIOS.items()]


def get_scenario(scenario_id: str) -> tuple[dict, ObservationBundle]:
    scenario = SCENARIOS.get(scenario_id)
    if scenario is None:
        raise KeyError(scenario_id)
    meta = {k: deepcopy(v) for k, v in scenario.items() if k != "evidence"}
    meta["id"] = scenario_id
    return meta, ObservationBundle.model_validate(deepcopy(scenario["evidence"]))
