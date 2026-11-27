package io.chronosnexus.scheduling;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.graph.Location;
import io.chronosnexus.graph.Route;
import io.chronosnexus.routing.RoutePlanner;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MissionSchedulerTest {
    private final GalaxyGraph graph = new GalaxyGraph();
    private final MissionScheduler scheduler = new MissionScheduler(new RoutePlanner(graph), 1);

    @Test
    void schedulesUrgentCargoFirstAndWaitsForSharedCapacity() {
        addRoute("A", "B", 2, 1, 10, 1);
        var result = scheduler.schedule(List.of(mission("low", "A", "B", 1, 8),
                mission("high", "A", "B", 2, 8)),
                List.of(ship("one", "A", 10, 1, 1), ship("two", "A", 10, 1, 1)));

        assertEquals(List.of("high", "low"),
                result.assignments().stream().map(a -> a.mission().id()).toList());
        assertEquals(0, result.assignments().get(0).departure());
        assertEquals(3, result.assignments().get(1).departure());
        assertEquals(6, result.assignments().get(1).arrival());
    }

    @Test
    void accountsForRepositioningAndReusesTheShipFromItsNewLocation() {
        addRoute("C", "A", 4, 2, 10, 0);
        addRoute("A", "B", 6, 3, 10, 0);
        addRoute("B", "C", 2, 1, 10, 0);
        var result = scheduler.schedule(List.of(mission("first", "A", "B", 3, 8),
                mission("second", "B", "C", 2, 8), mission("third", "C", "A", 1, 10)),
                List.of(ship("one", "C", 6, 2, 1)));

        var first = result.assignments().get(0);
        assertEquals("CA", first.repositioning().get(0).route().id());
        assertEquals(2, first.departure());
        assertEquals(5, first.arrival());
        assertEquals(5, first.fuelUsed());
        assertEquals(5, result.assignments().get(1).departure());
        assertEquals(Schedule.Reason.NO_ROUTE_WITHIN_FUEL, result.deferred().get(0).reason());
    }

    @Test
    void explainsImpossibleDeadlinesAndReliabilityRequirements() {
        addRoute("A", "B", 4, 1, 10, 0);
        var reliable = new Mission("reliable", "A", "B", "food", 6, 10, 1, 0, 0.95);
        var result = scheduler.schedule(List.of(mission("late", "A", "B", 2, 3), reliable),
                List.of(ship("one", "A", 10, 1, 0.9)));

        assertEquals(List.of(Schedule.Reason.DEADLINE, Schedule.Reason.RELIABILITY),
                result.deferred().stream().map(Schedule.Deferred::reason).toList());
        assertEquals(0, result.assignments().size());
    }

    @Test
    void usesAnAlternativeWhenTheFastestRouteCannotCarryTheCargo() {
        addRoute("A", "B", 1, 1, 5, 0);
        addRoute("A", "C", 2, 1, 10, 0);
        addRoute("C", "B", 2, 1, 10, 0);
        var result = scheduler.schedule(List.of(mission("cargo", "A", "B", 1, 5)),
                List.of(ship("one", "A", 10, 1, 1)));

        assertEquals(4, result.assignments().get(0).arrival());
    }

    @Test
    void keepsSlowerRepositioningThatLeavesEnoughFuel() {
        addRoute("C", "A", 1, 5, 10, 0);
        addRoute("C", "X", 2, 1, 10, 0);
        addRoute("X", "A", 2, 1, 10, 0);
        addRoute("A", "B", 1, 3, 10, 0);
        var result = scheduler.schedule(List.of(mission("m", "A", "B", 1, 5)),
                List.of(ship("s", "C", 6, 1, 1)));
        assertEquals(5, result.assignments().get(0).arrival());
    }

    @Test
    void keepsReliableAndUncongestedAlternatives() {
        addRoute("A", "B", 3, 1, 10, 0);
        addRoute("A", "C", 2, 1, 10, 0);
        addRoute("C", "B", 2, 1, 10, 0);
        graph.addRoute(new Route("unsafe", "A", "B", Route.Kind.STANDARD, 1, 1, 1, 0, 10, 0.5, true, 0));
        var missions = List.of(new Mission("first", "A", "B", "food", 10, 4, 2, 0, 0.9),
                new Mission("second", "A", "B", "food", 10, 4, 1, 0, 0.9));
        var result = scheduler.schedule(missions, List.of(ship("s", "A", 6, 1, 1), ship("t", "A", 6, 1, 1)));
        assertEquals(List.of(3.0, 4.0), result.assignments().stream().map(Schedule.Assignment::arrival).toList());
    }

    @Test
    void skipsAProvablyLosingShipWithoutExpandingAnotherState() {
        addRoute("A", "B", 2, 1, 10, 0);
        var planner = new RoutePlanner(graph);
        var scheduler = new MissionScheduler(planner, 0);
        var missions = List.of(mission("m", "A", "B", 1, 4));
        var first = ship("a", "A", 4, 1, 1);
        var second = ship("b", "A", 4, 1, 1);
        var alone = scheduler.schedule(missions, List.of(first));
        long states = planner.searchStats().states();
        assertEquals(alone, scheduler.schedule(missions, List.of(first, second)));
        assertEquals(states * 2, planner.searchStats().states());
    }

    @Test
    void anUpdatedBoundAllowsZeroTimeRepositioningAndWinningTies() {
        addRoute("A", "B", 4, 1, 10, 0);
        addRoute("C", "A", 0, 1, 10, 0);
        var first = ship("z", "A", 4, 1, 1);
        var cheaper = new Spacecraft("y", "C", 10, 10, 4, 1, 0, 1, 0);
        var earlierId = new Spacecraft("x", "C", 10, 10, 4, 1, 0, 1, 0);
        var missions = List.of(mission("m", "A", "B", 1, 4));
        var result = scheduler.schedule(missions, List.of(first, cheaper, earlierId));
        assertEquals("x", result.assignments().get(0).spacecraftId());
        assertEquals(4, result.assignments().get(0).arrival());
    }

    @Test
    void fasterShipCanWinEvenWhenItBecomesAvailableLater() {
        addRoute("A", "B", 6, 1, 10, 0);
        var fast = new Spacecraft("z", "A", 10, 10, 4, 3, 1, 1, 1);
        var result = scheduler.schedule(List.of(mission("m", "A", "B", 1, 8)),
                List.of(ship("a", "A", 4, 1, 1), fast));
        assertEquals("z", result.assignments().get(0).spacecraftId());
        assertEquals(3, result.assignments().get(0).arrival());
    }

    private void addRoute(String from, String to, double time, double fuel, double capacity, double delay) {
        for (String id : List.of(from, to)) {
            if (graph.findLocation(id).isEmpty()) {
                graph.addLocation(new Location(id, Location.Kind.STATION, 0, 0, 0, null));
            }
        }
        graph.addRoute(new Route(from + to, from, to, Route.Kind.STANDARD, 1, time,
                fuel, 0, capacity, 1, true, delay));
    }

    private static Mission mission(String id, String from, String to, int priority, double deadline) {
        return new Mission(id, from, to, "food", 6, deadline, priority, 0, 0);
    }

    private static Spacecraft ship(String id, String location, double fuel, double speed, double reliability) {
        return new Spacecraft(id, location, 10, 10, fuel, speed, 0, reliability, 1);
    }
}
