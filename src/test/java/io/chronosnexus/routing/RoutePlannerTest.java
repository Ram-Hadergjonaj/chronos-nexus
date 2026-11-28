package io.chronosnexus.routing;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.graph.Location;
import io.chronosnexus.graph.Route;
import io.chronosnexus.scheduling.Mission;
import io.chronosnexus.scheduling.Spacecraft;
import io.chronosnexus.scheduling.TravelLeg;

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
    void canReturnToTheStartingLocationAfterPickup() {
        var outward = route("AB", "A", "B", 1, true);
        var homeward = route("BA", "B", "A", 2, true);
        graph.addRoute(outward);
        graph.addRoute(homeward);
        var mission = new Mission("delivery", "B", "A", "food", 1, 10, 1, 0, 0);
        var ship = new Spacecraft("ship", "A", 10, 10, 10, 1, 0, 1, 0);

        var plan = planner.missionRoute(mission, ship, 0, (route, hour) -> hour, 4).assignment();
        assertEquals(List.of(new TravelLeg(outward, 0, 1)), plan.repositioning());
        assertEquals(List.of(new TravelLeg(homeward, 4, 6)), plan.delivery());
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

    @Test
    void profilesCanFavorSpeedOrFuelAndSafety() {
        var quick = new Route("quick", "A", "B", Route.Kind.WORMHOLE, 20, 2, 8, 0.4, 500, 0.6, true);
        var safe = new Route("safe", "A", "B", Route.Kind.STANDARD, 10, 6, 2, 0.1, 500, 0.95, true);
        graph.addRoute(quick);
        graph.addRoute(safe);
        var cargo = new CostProfile(1, 1, 2, 3, 4, 0, new CostProfile.Scales(10, 2, 2));

        assertEquals(List.of(quick), planner.fastestRoute("A", "B").orElseThrow().routes());
        var result = planner.findRoute("A", "B", cargo, Double.POSITIVE_INFINITY).orElseThrow();
        assertEquals(List.of(safe), result.routes());
        assertEquals(6.5, result.cost(), 1e-9);
    }

    @Test
    void keepsSlowerArrivalWhenItLeavesEnoughFuelForTheLastLeg() {
        var quick = new Route("quick", "A", "B", Route.Kind.WORMHOLE, 10, 1, 8, 0.1, 500, 0.98, true);
        var slow = new Route("slow", "A", "B", Route.Kind.STANDARD, 10, 4, 3, 0.1, 500, 0.98, true);
        var last = new Route("last", "B", "C", Route.Kind.STANDARD, 10, 2, 5, 0.1, 500, 0.98, true);
        graph.addRoute(quick);
        graph.addRoute(slow);
        graph.addRoute(last);
        graph.addRoute(new Route("loop", "B", "B", Route.Kind.STANDARD, 0, 0, 0, 0, 500, 1, true));

        assertEquals(List.of(quick, last), planner.fastestRoute("A", "C").orElseThrow().routes());
        var result = planner.findRoute("A", "C", CostProfile.FASTEST, 8).orElseThrow();
        assertEquals(List.of(slow, last), result.routes());
        assertEquals(6, result.cost());
        assertEquals(8, result.fuelUsed());
        assertTrue(planner.findRoute("A", "C", CostProfile.FASTEST, 7).isEmpty());
    }

    @Test
    void accountsForDelayMarginsWhenTheProfileRequestsThem() {
        var uncertain = new Route("uncertain", "A", "B", Route.Kind.WORMHOLE,
                10, 2, 3, 0.1, 500, 0.98, true, 5);
        var steady = route("steady", "A", "B", 4, true);
        var last = new Route("last", "B", "C", Route.Kind.STANDARD,
                10, 3, 3, 0.1, 500, 0.98, true, 1);
        graph.addRoute(uncertain);
        graph.addRoute(steady);
        graph.addRoute(last);
        graph.setRouteAvailable("uncertain", false);
        graph.setRouteAvailable("uncertain", true);
        var buffered = new CostProfile(0, 1, 0, 0, 0, 1, new CostProfile.Scales(1, 1, 1));

        var fastest = planner.fastestRoute("A", "C").orElseThrow();
        assertEquals(5, fastest.expectedTravelTime());
        assertEquals(6, fastest.delayMargin());
        var result = planner.findRoute("A", "C", buffered, Double.POSITIVE_INFINITY).orElseThrow();
        assertEquals(List.of(steady, last), result.routes());
        assertEquals(8, result.cost());
    }

    private static Route route(String id, String from, String to, double time, boolean available) {
        return new Route(id, from, to, Route.Kind.STANDARD, 10, time, 3, 0.1, 500, 0.98, available);
    }
}
