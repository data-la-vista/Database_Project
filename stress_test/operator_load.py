from locust import task, between, events
from typing import Literal
from http import HTTPStatus
from collections import deque
from locust.exception import StopUser
from base_auth import BaseAuthUser
from config import (
    GRAPH_PATH,
    OP_START,
    OP_END,
    PING_MIN_S,
    PING_MAX_S,
    DEFAULT_PASSWORD,
    STEP_METERS,
    ON_SCENE_MAX_S,
    ON_SCENE_MIN_S,
)
from graph_encapsulation import GraphEncapsulation
from models import *
import gevent
from gevent.event import Event
import json
import random
import signal
import websocket

graphEncapsulation = GraphEncapsulation(GRAPH_PATH)
AVAILABLE_OP_IDS = deque(range(OP_START, OP_END + 1))


@events.init.add_listener
def _register_graceful_quit(environment, **kwargs):
    if not hasattr(signal, "SIGUSR1"):
        return

    def _quit_on_usr1():
        if environment.runner is not None:
            environment.runner.quit()

    gevent.signal_handler(signal.SIGUSR1, _quit_on_usr1)


class OperatorUser(BaseAuthUser):
    role: Literal["CITIZEN", "OPERATOR"] = "OPERATOR"
    wait_time = between(PING_MIN_S, PING_MAX_S)

    def on_start(self) -> None:
        self.ws: websocket.WebSocket | None = None
        self._ws_greenlet: gevent.Greenlet | None = None
        self._stopping = False
        self.assignment_ready = Event()

        if not AVAILABLE_OP_IDS:
            raise StopUser("IDS Wasnt given in intialization")
        self.op_indx = AVAILABLE_OP_IDS.popleft()
        self.authenticate(
            full_name=f"Operator {self.op_indx}",
            email=f"op_{self.op_indx}@load.test",
            password=DEFAULT_PASSWORD,
        )
        lat, lon = graphEncapsulation.get_operator_point()
        self.operator_coords = (lat, lon)
        self.active_incident: ActiveAssignmentResponse | None = None
        self.connect_ws()
        self.on_duty()
        # Run one initial check in case an assignment already existed before WS connected
        self.assignment_ready.set()

    def on_stop(self):
        self._stopping = True
        self.disconnect_ws()
        if self.userData is not None:
            self.off_duty()
        return super().on_stop()

    def connect_ws(self) -> None:
        ws_host = self.host.replace("https://", "wss://", 1).replace(
            "http://", "ws://", 1
        )
        try:
            self.ws = websocket.create_connection(
                f"{ws_host}/ws?token={self.userData.token}", timeout=60
            )
            self._ws_greenlet = gevent.spawn(self._ws_listen)
        except Exception as exc:
            raise StopUser(f"WebSocket connection failed: {exc}")

    def disconnect_ws(self) -> None:
        if self.ws is not None:
            try:
                self.ws.close()
            except Exception:
                pass
            self.ws = None
        if self._ws_greenlet is not None:
            self._ws_greenlet.kill(block=False)
            self._ws_greenlet = None

    def _ws_listen(self) -> None:
        while not self._stopping and self.ws is not None:
            try:
                raw = self.ws.recv()
            except websocket.WebSocketTimeoutException:
                try:
                    self.ws.send("ping")
                except Exception:
                    break
                continue
            except Exception:
                break

            if raw and raw != "pong":
                try:
                    if json.loads(raw).get("type") == "ASSIGNMENT_CREATED":
                        self.assignment_ready.set()
                except ValueError:
                    pass

    @task
    def check_assignment(self):
        if self.assignment_ready.is_set():
            self.assignment_ready.clear()
            check_assignment_url = "/api/operators/me/assignment"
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
        else:
            self.update_location(self.operator_coords[0], self.operator_coords[1])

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
            origin=origin_dict, dest=dest_dict, step_meters=STEP_METERS
        )

        for p in way_points:
            self.update_location(p[0], p[1])
            self.wait()
        self.mark_arrived()
        gevent.sleep(random.uniform(ON_SCENE_MIN_S, ON_SCENE_MAX_S))
        self.mark_resolve()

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
                res.failure("Failed assignning Resolving")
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
            if res.status_code == HTTPStatus.CONFLICT:
                res.failure("Testing was closed allegedly")
            elif res.status_code == HTTPStatus.OK:
                res.success()
            else:
                res.failure("failure in puttin the operator on duty")
