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
