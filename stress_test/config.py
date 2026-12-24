import os
from pathlib import Path

HOST = os.getenv("HOST", "http://localhost:8080")
TIER = os.getenv("TIER", "BASELINE").upper()
GRAPH_PATH = Path(__file__).parent / "graph" / "alexandria_graph.graphml"

TIERS = {
    "SMOKE": {
        "SIMULATED_OPERATORS": 5,
        "INCIDENTS": 15,
        "TIME_WINDOW": 30,
        "CITIZEN_USERS": 5,
    },
    "BASELINE": {
        "SIMULATED_OPERATORS": 100,
        "INCIDENTS": 1000,
        "TIME_WINDOW": 5 * 60,
        "CITIZEN_USERS": 20,
    },
    "STRESS": {
        "SIMULATED_OPERATORS": 500,
        "INCIDENTS": 5000,
        "TIME_WINDOW": 5 * 60,
        "CITIZEN_USERS": 50,
    },
    "SPIKE": {
        "SIMULATED_OPERATORS": 1000,
        "INCIDENTS": 1000,
        "TIME_WINDOW": 30,
        "CITIZEN_USERS": 100,
    },
}
DEFAULT_PASSWORD = os.getenv("LOAD_TEST_PASSWORD", "LoadTest123!")
if TIER not in TIERS:
    raise ValueError("Tier doesnt exist")
ACTIVE_TIER = TIERS[TIER]

OP_START = int(os.getenv("OP_START", "1"))
OP_END = int(os.getenv("OP_END", str(ACTIVE_TIER["SIMULATED_OPERATORS"])))

SPEED_M_S = 33.33  # 120 km/h
PING_MIN_S = 2.0
PING_MAX_S = 3.0
STEP_METERS = SPEED_M_S * ((PING_MIN_S + PING_MAX_S) / 2)  # ~83.3 m per 2.5 s
ON_SCENE_MIN_S = 0.0
ON_SCENE_MAX_S = 2.0
