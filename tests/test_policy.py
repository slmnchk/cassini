"""Policy tests serve as executable definitions of the demo claims."""

import unittest

from backend.geometry import circle_entirely_inside_rectangle, envelope_radius
from backend.models import Geofence, MotionAnchor, Position
from backend.policy import evaluate
from backend.scenarios import get_scenario, list_scenarios


class PolicyTests(unittest.TestCase):
    def test_all_three_scenarios_are_present(self):
        self.assertEqual({x["id"] for x in list_scenarios()}, {"normal", "tampered_nav", "false_fix"})

    def test_normal_arrival_allows(self):
        _, bundle = get_scenario("normal")
        result = evaluate(bundle)
        self.assertEqual(result.decision.value, "ALLOW")
        self.assertEqual(result.baseline_geofence.value, "ALLOW")
        self.assertEqual(result.osnma_only.value, "ALLOW")
        self.assertTrue(result.envelope_entirely_inside_geofence)

    def test_modified_nav_denies_even_if_reported_inside(self):
        _, bundle = get_scenario("tampered_nav")
        result = evaluate(bundle)
        self.assertEqual(result.decision.value, "DENY")
        self.assertEqual(result.baseline_geofence.value, "ALLOW")
        self.assertEqual(result.osnma_only.value, "DENY")
        self.assertIn("NAVIGATION_DATA_NOT_AUTHENTICATED", result.reasons)

    def test_false_position_denied_despite_good_nav_flag(self):
        _, bundle = get_scenario("false_fix")
        result = evaluate(bundle)
        self.assertEqual(result.decision.value, "DENY")
        self.assertEqual(result.osnma_only.value, "ALLOW")
        self.assertIn("INDEPENDENT_POSITION_CONFLICT", result.reasons)
        self.assertIn("REACHABLE_REGION_NOT_CONTAINED", result.reasons)

    def test_missing_independent_sensor_is_fail_closed(self):
        _, bundle = get_scenario("normal")
        bundle.independent_position = None
        result = evaluate(bundle)
        self.assertEqual(result.decision.value, "DENY")
        self.assertIn("INDEPENDENT_CORROBORATION_MISSING", result.reasons)

    def test_missing_motion_anchor_is_fail_closed(self):
        _, bundle = get_scenario("normal")
        bundle.anchor = None
        self.assertEqual(evaluate(bundle).decision.value, "DENY")

    def test_circle_exactly_on_border_is_allowed(self):
        box = Geofence(min_x=0, max_x=100, min_y=0, max_y=80)
        self.assertTrue(circle_entirely_inside_rectangle(Position(x=10, y=10), 10, box))
        self.assertFalse(circle_entirely_inside_rectangle(Position(x=9, y=10), 10, box))

    def test_acceleration_expands_uncertainty(self):
        anchor = MotionAnchor(position=Position(x=50, y=50), age_seconds=4,
                              initial_uncertainty_m=2, initial_speed_bound_mps=3,
                              max_acceleration_mps2=1)
        self.assertEqual(envelope_radius(anchor), 22)


if __name__ == "__main__":
    unittest.main()
