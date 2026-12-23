from locust import HttpUser, constant, SequentialTaskSet, task, between
from locust.exception import StopUser
import string
from pydantic import ValidationError
from typing import Literal
import secrets
from models import *
from http import HTTPStatus
from pathlib import Path
from graph_encapsulation import GraphEncapsulation

USERNAME_CHARACTERS = string.ascii_letters
PASSWORD_CHARACTERS = string.ascii_letters + string.digits
PHONE_CHARACTERS = string.digits
SPRINGBOOT_URL = "http://localhost:8080"
GRAPH_PATH = Path(__file__).parent / "graph" / "alexandria_graph.graphml"

graphEncapsulation = GraphEncapsulation(GRAPH_PATH)

Configurations = {
    "BASELINE": {
        "SIMULATED_OPERATORS": 100,
        "INCIDENTS": 1000,
        "TIME_WINDOW": 5 * 60,
    },
    "STRESS": {
        "SIMULATED_OPERATORS": 500,
        "INCIDENTS": 5000,
        "TIME_WINDOW": 5 * 60,
    },
    "SPIKE": {
        "SIMULATED_OPERATORS": 1000,
        "INCIDENTS": 1000,
        "TIME_WINDOW": 30,
    },
}


class BaseAuthUser(HttpUser):
    abstract = True
    host = SPRINGBOOT_URL
    role: Literal["CITIZEN", "OPERATOR"]
    userData: AuthResponse

    def on_start(self) -> None:
        self.signup(self.role)

    def signup(self, role: Literal["CITIZEN", "OPERATOR"]):
        fullName: str = "".join(secrets.choice(USERNAME_CHARACTERS) for _ in range(8))
        password: str = "".join(secrets.choice(PASSWORD_CHARACTERS) for _ in range(8))
        phoneNumber: str = (
            "01"
            + secrets.choice(["0", "1", "2", "5"])
            + "".join(secrets.choice(PHONE_CHARACTERS) for _ in range(8))
        )
        email = fullName.lower() + "@gmail.com"
        userRole = role

        self.signupUser = signUpRequest(
            fullName=fullName,
            email=email,
            password=password,
            role=userRole,
            phoneNumber=phoneNumber,
        )
        signUpUrl = "/api/auth/signup"
        with self.client.post(
            signUpUrl, json=self.signupUser.model_dump(), catch_response=True
        ) as res:
            if res.status_code != HTTPStatus.CREATED:
                res.failure(f"Failure in signup endpoint: {res.status_code} {res.text}")
                raise StopUser("user stoped at line 69")
            try:
                data = res.json()
                self.userData = AuthResponse.model_validate(data)
            except:
                res.failure("Failure occured in line 76 stress test")
                raise StopUser("User stopped")
            self.client.headers.update(
                {"Authorization": f"Bearer {self.userData.token}"}
            )
            res.success()

    def signin(self):
        signInUrl = "/api/auth/login"
        with self.client.post(
            signInUrl,
            json={
                "email": self.userData.user.email,
                "password": self.signupUser.password,
            },
            catch_response=True,
        ) as res:
            if res.status_code != HTTPStatus.OK:
                res.failure("Failure in signin endpoint")
                raise StopUser("User stopped")
            try:
                data = res.json()
                self.userData = AuthResponse.model_validate(data)
            except:
                res.failure("Failure occured in line 76 stress test")
                raise StopUser("User stopped")
            self.client.headers.update(
                {"Authorization": f"Bearer {self.userData.token}"}
            )
            res.success()


class CitizenFlow(SequentialTaskSet):
    incident_response: IncidentResponse | None = None
    current_node_id: int | None = None

    @task
    def create_Incident(self):
        self.current_node_id = graphEncapsulation.get_random_node()
        lat, lon = graphEncapsulation.get_coords(self.current_node_id)
        severity = secrets.choice([1, 2, 3, 4, 5])

        create_incident_request = CreateIncidentRequest(
            latitude=lat, longitude=lon, severity=severity
        )

        create_incident_url = "/api/incidents"
        with self.client.post(
            create_incident_url,
            json=create_incident_request.model_dump(),
            catch_response=True,
        ) as res:
            if res.status_code != HTTPStatus.CREATED:
                res.failure(f"Failed to create incident: {res.status_code} {res.text}")
                graphEncapsulation.remove_busy_node(self.current_node_id)
                raise StopUser("Failure creating an incident")
            try:
                data = res.json()
                self.incident_response = IncidentResponse.model_validate(data)
                res.success()
            except (ValueError, ValidationError) as exc:
                res.failure(f"Invalid incident payload: {exc}")
                graphEncapsulation.remove_busy_node(self.current_node_id)
                raise StopUser("Invalid incident payload")

    @task
    def is_incident_finished(self):
        assert self.incident_response is not None
        get_incident_id_url = f"/api/incidents/{self.incident_response.incidentId}"
        while True:
            resolved = False
            with self.client.get(
                get_incident_id_url, catch_response=True, name="/api/incidents/[id]"
            ) as res:
                if res.status_code != HTTPStatus.OK:
                    res.failure(f"Poll failed: {res.status_code} {res.text}")
                else:
                    try:
                        data = res.json()
                        self.incident_response = IncidentResponse.model_validate(data)
                        resolved = self.incident_response.status == "RESOLVED"
                        res.success()
                    except (ValueError, ValidationError) as exc:
                        res.failure(f"Invalid poll payload: {exc}")

            if resolved:
                if self.current_node_id is not None:
                    graphEncapsulation.remove_busy_node(self.current_node_id)
                raise StopUser("Incident resolved")
            self.wait()


class citizenUser(BaseAuthUser):
    role: Literal["CITIZEN", "OPERATOR"] = "CITIZEN"
    wait_time = between(1, 3)

    tasks = [CitizenFlow]


class OperatorUser(BaseAuthUser):
    role: Literal["CITIZEN", "OPERATOR"] = "OPERATOR"
    wait_time = between(2, 3)

    def on_start(self) -> None:
        super().on_start()
        lat, lon = graphEncapsulation.get_operator_point()
        self.operator_coords = (lat, lon)
        self.active_incident: ActiveAssignmentResponse | None = None
        self.on_duty()

    def on_stop(self):
        self.off_duty()
        return super().on_stop()

    @task
    def check_assignment(self):
        check_assignment_url = "/api/operators/me/assignment"
        while True:
            with self.client.get(check_assignment_url, catch_response=True) as res:
                if res.status_code == HTTPStatus.NOT_FOUND:
                    res.success()
                elif res.status_code == HTTPStatus.OK:
                    data = res.json()
                    self.active_incident = ActiveAssignmentResponse.model_validate(data)
                    res.success()
                else:
                    res.failure(
                        f"Failed assignment check: {res.status_code} {res.text}"
                    )
            if self.active_incident:
                try:
                    self.go_to_incident()
                finally:
                    self.active_incident = None
            self.wait()

    def go_to_incident(self):
        origin_node = graphEncapsulation.get_coords(
            graphEncapsulation.get_nearest_node(
                self.operator_coords[0], self.operator_coords[1]
            )[0]
        )

        dest_node = graphEncapsulation.get_coords(
            graphEncapsulation.get_nearest_node(
                self.active_incident.incidentLatitude,
                self.active_incident.incidentLongitude,
            )[0]
        )
        origin_dict = {"lat": origin_node[0], "lon": origin_node[1]}
        dest_dict = {"lat": dest_node[0], "lon": dest_node[1]}
        way_points: list[tuple[float, float]] = graphEncapsulation.get_trip_waypoints(
            origin=origin_dict, dest=dest_dict, step_meters=83.33
        )

        for p in way_points:
            self.update_location(p[0], p[1])
            self.wait()
        self.mark_arrived()
        self.wait()
        self.mark_resolve()
        self.wait()

    def update_location(self, lat: float, lon: float):
        update_location_url = "/api/operators/location"

        with self.client.post(
            update_location_url,
            json={"latitude": lat, "longitude": lon},
            catch_response=True,
        ) as res:
            if res.status_code != HTTPStatus.OK:
                res.failure("Failure updating the location line 203")
            else:
                lat, lon = res.json()["latitude"], res.json()["longitude"]
                self.operator_coords = (lat, lon)
                res.success()

    def mark_arrived(self):
        incident_arrive_url = (
            f"/api/assignments/{self.active_incident.assignmentId}/arrive"
        )
        with self.client.post(
            incident_arrive_url,
            catch_response=True,
            name="/api/assignments/[id]/arrive",
        ) as res:
            if res.status_code != HTTPStatus.OK:
                res.failure("Failed assignning Arrival")
            else:
                res.success()

    def mark_resolve(self):
        incident_resolve_url = (
            f"/api/assignments/{self.active_incident.assignmentId}/resolve"
        )
        with self.client.post(
            incident_resolve_url,
            catch_response=True,
            name="/api/assignments/[id]/resolve",
        ) as res:
            if res.status_code != HTTPStatus.OK:
                res.failure("Failed assignning Arrival")
            else:
                res.success()

    def on_duty(self):
        on_duty_url = "/api/operators/duty/on"
        with self.client.post(
            on_duty_url,
            json={
                "latitude": self.operator_coords[0],
                "longitude": self.operator_coords[1],
            },
            catch_response=True,
        ) as res:
            if res.status_code != HTTPStatus.OK:
                res.failure("failure in puttin the operator on duty")
            else:
                res.success()

    def off_duty(self):
        off_duty_url = "/api/operators/duty/off"
        with self.client.post(
            off_duty_url,
            catch_response=True,
        ) as res:
            if res.status_code != HTTPStatus.OK:
                res.failure("failure in puttin the operator on duty")
            if res.status_code == HTTPStatus.CONFLICT:
                res.failure("Testing was closed allegedly")
            else:
                res.success()
