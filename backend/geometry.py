"""The deliberately conservative local-metres geometry used by the MVP."""

from math import hypot

from .models import Geofence, MotionAnchor, Position


def distance(a: Position, b: Position) -> float:
    return hypot(a.x - b.x, a.y - b.y)


def inside_rectangle(p: Position, g: Geofence) -> bool:
    return g.min_x <= p.x <= g.max_x and g.min_y <= p.y <= g.max_y


def envelope_radius(anchor: MotionAnchor) -> float:
    t = anchor.age_seconds
    return (
        anchor.initial_uncertainty_m
        + anchor.initial_speed_bound_mps * t
        + 0.5 * anchor.max_acceleration_mps2 * t**2
    )


def circle_entirely_inside_rectangle(center: Position, radius: float, g: Geofence) -> bool:
    """Exact containment for an axis-aligned rectangle and an Euclidean circle."""
    if not inside_rectangle(center, g):
        return False
    return all(
        gap >= radius
        for gap in (center.x - g.min_x, g.max_x - center.x,
                    center.y - g.min_y, g.max_y - center.y)
    )
