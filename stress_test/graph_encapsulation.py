import osmnx as ox
import networkx as nx
from pathlib import Path
from shapely.geometry import LineString
from pyproj import Transformer
from sklearn.neighbors import BallTree
import numpy as np
from numpy.typing import NDArray

GRAPH_PATH = Path(__file__).parent / "graph" / "alexandria_graph.graphml"
CENTER = (31.201760, 29.915820)
OPERATING_RADIUS = 1000
BOUNDING_RADIUS = 1500
EARTH_RADIUS_M = 6_371_000.0


class GraphEncapsulation:
    lat_lon_graph: nx.MultiDiGraph
    meter_graph: nx.MultiDiGraph
    to_wgs84: Transformer
    _tree: BallTree
    _node_ids: NDArray
    _busy_ids: set[int]

    def __init__(self, path: Path) -> None:
        self.__load_or_save_graph(path=path)
        self.__project_graph()
        self.__make_transformer()
        self.__mave_nodeIds()
        self.__operating_radius_nodes()
        self._busy_ids = set()

    def __load_or_save_graph(self, path: Path):

        if path.exists():
            self.lat_lon_graph = ox.load_graphml(path)
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            apiGraph: nx.MultiDiGraph = ox.graph_from_point(
                center_point=CENTER,
                network_type="drive",
                simplify=True,
                dist=BOUNDING_RADIUS,
            )

            apiGraph = ox.truncate.largest_component(apiGraph, strongly=True)
            apiGraph = ox.add_edge_speeds(apiGraph, fallback=35)
            apiGraph = ox.add_edge_travel_times(apiGraph)

            self.lat_lon_graph = apiGraph
            ox.save_graphml(self.lat_lon_graph, path)

    def __project_graph(self):
        g_project = ox.projection.project_graph(self.lat_lon_graph)
        self.meter_graph = g_project

    def __make_transformer(self):
        self.to_wgs84 = Transformer.from_crs(
            self.meter_graph.graph["crs"], "EPSG:4326", always_xy=True
        )

    def __mave_nodeIds(self):
        self._node_ids: NDArray = np.array(list(self.lat_lon_graph.nodes))

        coords_rad = np.radians(
            [
                (self.lat_lon_graph.nodes[n]["y"], self.lat_lon_graph.nodes[n]["x"])
                for n in self._node_ids
            ]
        )

        self._tree = BallTree(coords_rad, metric="haversine")

    def get_nearest_node(self, lat: float, lon: float) -> tuple[int, float]:

        dist_rad, idx = self._tree.query(np.radians([[lat, lon]]), k=1)
        node_id = int(self._node_ids[idx[0, 0]])
        dist = float(dist_rad[0, 0] * EARTH_RADIUS_M)
        return node_id, dist

    def get_coords(self, node_id: int) -> tuple[float, float]:
        data = self.lat_lon_graph.nodes[node_id]
        return float(data["y"]), float(data["x"])

    def get_shortest_route(self, orig, dest):

        orig_node, _ = self.get_nearest_node(orig["lat"], orig["lon"])
        dest_node, _ = self.get_nearest_node(dest["lat"], dest["lon"])

        route = nx.shortest_path(
            self.lat_lon_graph, orig_node, dest_node, weight="travel_time"
        )
        return route

    def get_linestring_from_route(self, route: list[int], weight: str = "travel_time"):
        path_nodes = []

        for u, v in zip(route[:-1], route[1:]):
            edge = min(self.meter_graph[u][v].values(), key=lambda d: d[weight])

            if "geometry" in edge:
                seg = list(edge["geometry"].coords)
            else:
                seg = [
                    (
                        self.meter_graph.nodes[u]["x"],
                        self.meter_graph.nodes[u]["y"],
                    ),
                    (
                        self.meter_graph.nodes[v]["x"],
                        self.meter_graph.nodes[v]["y"],
                    ),
                ]
            if path_nodes:
                path_nodes.extend(seg[1:])
            else:
                path_nodes.extend(seg)
        return LineString(path_nodes)

    def __operating_radius_nodes(self):
        self._inner_nodes = [
            n
            for n, data in self.lat_lon_graph.nodes(data=True)
            if ox.distance.great_circle(data["y"], data["x"], CENTER[0], CENTER[1])
            <= OPERATING_RADIUS
        ]

    def interpolate_route(
        self, route_line: LineString, speed_meters: float = 33.33
    ) -> list[tuple[float, float]]:
        distances = np.arange(0, route_line.length, speed_meters)

        pts_proj = [route_line.interpolate(float(d)) for d in distances]

        pts_proj.append(route_line.interpolate(route_line.length))

        lons, lats = self.to_wgs84.transform(
            [p.x for p in pts_proj], [p.y for p in pts_proj]
        )
        return list(zip(lats, lons))

    def get_random_node(self):
        available = [n for n in self._inner_nodes if n not in self._busy_ids]
        if not available:
            raise RuntimeError("No available nodes in operating radius")
        node_id = int(np.random.choice(available))
        self._busy_ids.add(node_id)
        return node_id

    def remove_busy_node(self, node_id: int):
        self._busy_ids.discard(node_id)

    def get_trip_waypoints(
        self,
        origin: dict[str, float],
        dest: dict[str, float],
        step_meters: float = 33.33,
    ) -> list[tuple[float, float]]:
        route = self.get_shortest_route(origin, dest)
        if len(route) < 2:
            return [(origin["lat"], origin["lon"]), (dest["lat"], dest["lon"])]
        route_line = self.get_linestring_from_route(route)
        return self.interpolate_route(route_line, speed_meters=step_meters)


if __name__ == "__main__":
    grap = GraphEncapsulation(path=GRAPH_PATH)
