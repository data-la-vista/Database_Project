from pydantic import BaseModel
from typing import Literal


class signUpRequest(BaseModel):
    fullName: str
    email: str
    password: str
    role: Literal["CITIZEN", "OPERATOR"]
    phoneNumber: str


class UserSummary(BaseModel):
    id: int
    fullName: str
    email: str
    role: Literal["CITIZEN", "OPERATOR"]


class AuthResponse(BaseModel):
    token: str
    tokenType: str
    expiresInMs: int
    user: UserSummary


class CreateIncidentRequest(BaseModel):
    latitude: float
    longitude: float
    severity: int
    description: str = "Incident report"


class AssignedOperatorSummary(BaseModel):
    assignmentId: int
    operatorId: int
    operatorName: str
    operatorStatus: str
    operatorLatitude: float | None = None
    operatorLongitude: float | None = None
    assignedAt: str | None = None
    arrivedAt: str | None = None
    resolvedAt: str | None = None


class IncidentResponse(BaseModel):
    incidentId: int
    citizenId: int
    latitude: float
    longitude: float
    severity: int
    description: str
    status: str
    createdAt: str
    virtualCreatedAt: str
    effectivePriority: float
    assignment: AssignedOperatorSummary | None = None


class ActiveAssignmentResponse(BaseModel):
    assignmentId: int
    operatorId: int
    incidentId: int
    incidentStatus: str
    severity: int
    description: str
    incidentLatitude: float
    incidentLongitude: float
    effectivePriority: float
    incidentCreatedAt: str
    assignedAt: str
    arrivedAt: str | None = None
