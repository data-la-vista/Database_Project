from locust import SequentialTaskSet, task, constant_throughput, constant
from locust.exception import StopUser
from pydantic import ValidationError
from typing import Literal
import secrets
from http import HTTPStatus
import time
from base_auth import BaseAuthUser
from config import GRAPH_PATH, ACTIVE_TIER, DEFAULT_PASSWORD
from collections import deque
from graph_encapsulation import GraphEncapsulation
from models import *
import gevent

graphEncapsulation = GraphEncapsulation(GRAPH_PATH)

TARGET_INCIDENTS = ACTIVE_TIER["INCIDENTS"]
TIME_WINDOW = ACTIVE_TIER["TIME_WINDOW"]
CITIZEN_USERS = ACTIVE_TIER["CITIZEN_USERS"]
AVAILABLE_CITIZEN_IDS = deque(range(1, CITIZEN_USERS + 1))

remaining_incidents = TARGET_INCIDENTS
in_flight = 0
Interval = TIME_WINDOW / TARGET_INCIDENTS
next_slot_time: float | None = None


class CitizenFlow(SequentialTaskSet):
    incident_response: IncidentResponse | None = None
    current_node_id: int | None = None

    @task
    def create_Incident(self):
        global remaining_incidents, in_flight, next_slot_time
        if remaining_incidents <= 0:
            raise StopUser("Incidents pool empty")

        remaining_incidents -= 1
        in_flight += 1

        now = time.monotonic()
        if next_slot_time is None:
            next_slot_time = now
        my_slot = next_slot_time
        next_slot_time += Interval
        delay = my_slot - now

        if delay > 0:
            gevent.sleep(delay)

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
                in_flight -= 1
                raise StopUser("Failure creating an incident")
            try:
                data = res.json()
                self.incident_response = IncidentResponse.model_validate(data)
                res.success()
            except (ValueError, ValidationError) as exc:
                res.failure(f"Invalid incident payload: {exc}")
                graphEncapsulation.remove_busy_node(self.current_node_id)
                in_flight -= 1
                raise StopUser("Invalid incident payload")

    @task
    def is_incident_finished(self):
        assert self.incident_response is not None
        gevent.spawn(
            self._poll_until_resolved,
            self.incident_response.incidentId,
            self.current_node_id,
        )

    def _poll_until_resolved(self, incident_id: int, node_id: int | None):
        global in_flight
        get_incident_id_url = f"/api/incidents/{incident_id}"
        while True:
            resolved = False
            with self.client.get(
                get_incident_id_url, catch_response=True, name="/api/incidents/[id]"
            ) as res:
                if res.status_code != HTTPStatus.OK:
                    res.failure(f"Poll failed: {res.status_code} {res.text}")
                else:
                    try:
                        incident = IncidentResponse.model_validate(res.json())
                        resolved = incident.status == "RESOLVED"
                        res.success()
                    except (ValueError, ValidationError) as exc:
                        res.failure(f"Invalid poll payload: {exc}")

            if resolved:
                if node_id is not None:
                    graphEncapsulation.remove_busy_node(node_id)
                in_flight -= 1
                break
            gevent.sleep(3)

    @task
    def report_incident(self):
        if remaining_incidents <= 0:
            while in_flight > 0:
                gevent.sleep(1)
            if self.user.environment.runner is not None:
                if self.user.environment.web_ui is None:
                    self.user.environment.runner.quit()
                else:
                    self.user.environment.runner.stop()
            raise StopUser("Incidents pool empty")


class citizenUser(BaseAuthUser):
    role: Literal["CITIZEN", "OPERATOR"] = "CITIZEN"
    wait_time = constant(0)

    tasks = [CitizenFlow]

    def on_start(self) -> None:
        if not AVAILABLE_CITIZEN_IDS:
            raise StopUser("Citizen users pool is empty")
        self.citizen_index = AVAILABLE_CITIZEN_IDS.popleft()
        self.authenticate(
            full_name=f"Citizen {self.citizen_index}",
            email=f"citizen_{self.citizen_index}@load.test",
            password=DEFAULT_PASSWORD,
        )
