package io.chronosnexus.routing;

import org.junit.jupiter.api.Test;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.graph.Location;
import io.chronosnexus.graph.Route;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RoutePruningTest {
    @Test
    void pruningMatchesExhaustiveSearchAcrossParallelRoutes() {
        int depth = 14;
        var graph = new GalaxyGraph();
        for (int i = 0; i <= depth; i++) {
            graph.addLocation(new Location("P" + i, Location.Kind.STATION, i, 0, 0, null));
        }
        for (int i = 0; i < depth; i++) {
            graph.addRoute(route("fast-" + i, i, 1));
            graph.addRoute(route("slow-" + i, i, 2));
        }

        double exhaustive = Double.POSITIVE_INFINITY;
        int combinations = 1 << depth;
        for (int choice = 0; choice < combinations; choice++) {
            int time = depth + Integer.bitCount(choice);
            if (time <= 2 * depth) {
                exhaustive = Math.min(exhaustive, time);
            }
        }

        var planner = new RoutePlanner(graph);
        var plan = planner.findRoute("P0", "P" + depth, CostProfile.FASTEST, 2 * depth).orElseThrow();

        assertEquals(exhaustive, plan.cost());
        assertEquals(depth + 1, planner.searchStats().states());
        assertEquals(depth, planner.searchStats().pruned());
    }

    private static Route route(String id, int from, int time) {
        return new Route(id, "P" + from, "P" + (from + 1), Route.Kind.STANDARD,
                1, time, time, 0, 10, 1, true);
    }
}
