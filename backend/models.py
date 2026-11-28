"""Strict data contracts for TrustEnvelope evidence and decisions."""

from enum import Enum
from typing import Literal

from pydantic import BaseModel, Field


class NavState(str, Enum):
    AUTHENTICATED = "AUTHENTICATED"
    FAILED = "FAILED"
    UNAVAILABLE = "UNAVAILABLE"


class DecisionState(str, Enum):
    ALLOW = "ALLOW"
    DENY = "DENY"


class Position(BaseModel):
    x: float
    y: float


class Geofence(BaseModel):
    min_x: float
    max_x: float
    min_y: float
    max_y: float


class NavEvidence(BaseModel):
    state: NavState
    source: Literal["synthetic-fixture", "verified-recorded", "live-verified"]
    detail: str


class MotionAnchor(BaseModel):
    position: Position
    age_seconds: float = Field(ge=0)
    initial_uncertainty_m: float = Field(ge=0)
    initial_speed_bound_mps: float = Field(ge=0)
    max_acceleration_mps2: float = Field(ge=0)


class ObservationBundle(BaseModel):
    asset_id: str
    operation: Literal["RELEASE_CARGO"]
    reported_position: Position
    independent_position: Position | None
    independent_sensor_name: str
    independent_error_bound_m: float = Field(ge=0)
    navigation: NavEvidence
    anchor: MotionAnchor | None
    geofence: Geofence
    position_tolerance_m: float = Field(ge=0)
    policy_id: str = "PORT-CARGO-V1"


class PolicyResult(BaseModel):
    decision: DecisionState
    reasons: list[str]
    baseline_geofence: DecisionState
    osnma_only: DecisionState
    reported_inside_geofence: bool
    envelope_entirely_inside_geofence: bool
    envelope_radius_m: float | None
    independent_discrepancy_m: float | None
    nav_state: NavState
    evidence_source: str
