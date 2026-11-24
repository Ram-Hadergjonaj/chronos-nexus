package io.chronosnexus.routing;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.graph.Location;
import io.chronosnexus.graph.Route;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoutePlannerTest {
    private GalaxyGraph graph;
    private RoutePlanner planner;

    @BeforeEach
    void setUp() {
        graph = new GalaxyGraph();
        for (String id : List.of("A", "B", "C", "D")) {
            graph.addLocation(new Location(id, Location.Kind.STATION, 0, 0, 0, null));
        }
        planner = new RoutePlanner(graph);
    }

    @Test
    void findsFastestDirectedRouteAndSkipsClosedEdges() {
        var ab = route("AB", "A", "B", 3, true);
        var bc = route("BC", "B", "C", 2, true);
        var ac = route("AC", "A", "C", 8, true);
        graph.addRoute(ab);
        graph.addRoute(bc);
        graph.addRoute(ac);
        graph.addRoute(route("closed", "A", "C", 1, false));

        var result = planner.fastestRoute("A", "C").orElseThrow();
        assertEquals(List.of(ab, bc), result.routes());
        assertEquals(5, result.cost());
        assertTrue(planner.fastestRoute("C", "A").isEmpty());

        graph.setRouteAvailable("BC", false);
        assertEquals(List.of(ac), planner.fastestRoute("A", "C").orElseThrow().routes());
    }

    @Test
    void handlesUnreachableAndIdenticalEndpoints() {
        assertTrue(planner.fastestRoute("A", "D").isEmpty());
        assertEquals(new Itinerary(List.of(), 0), planner.fastestRoute("A", "A").orElseThrow());
    }

    private static Route route(String id, String from, String to, double time, boolean available) {
        return new Route(id, from, to, Route.Kind.STANDARD, 10, time, 3, 0.1, 500, 0.98, available);
    }
}
