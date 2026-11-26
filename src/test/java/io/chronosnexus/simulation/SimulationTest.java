package io.chronosnexus.simulation;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.graph.Location;
import io.chronosnexus.graph.Route;
import io.chronosnexus.routing.CostProfile;
import io.chronosnexus.routing.RoutePlanner;
import io.chronosnexus.scheduling.Mission;
import io.chronosnexus.scheduling.MissionScheduler;
import io.chronosnexus.scheduling.Schedule;
import io.chronosnexus.scheduling.Spacecraft;
import io.chronosnexus.supply.Stock;
import io.chronosnexus.supply.StockForecast;
import io.chronosnexus.supply.SupplyPlanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimulationTest {
    @Test
    void changesOnlyAffectedPlansOnClosureAndMatchesTheFullBaseline() {
        var missions = List.of(mission("affected", "A", "B", 3), mission("independent", "D", "E", 1));
        var fleet = List.of(ship("first", "A", 5), ship("second", "D", 5));
        var events = List.<GalaxyEvent>of(new GalaxyEvent.RouteStatus(2, "AB", false));

        var local = simulation(network()).run(missions, fleet, events, Simulation.Replanning.LOCAL);
        var full = simulation(network()).run(missions, fleet, events, Simulation.Replanning.FULL);

        assertEquals(List.of("independent"), local.changes().get(0).retained());
        assertEquals(List.of("affected"), local.changes().get(0).reconsidered());
        assertEquals(2, full.changes().get(0).reconsidered().size());
        assertEquals(full.schedule().assignments().size(), local.schedule().assignments().size());
        assertEquals(full.schedule().assignments().stream().mapToDouble(Schedule.Assignment::arrival).sum(),
                local.schedule().assignments().stream().mapToDouble(Schedule.Assignment::arrival).sum());
        var affected = local.schedule().assignments().stream()
                .filter(plan -> plan.mission().id().equals("affected")).findFirst().orElseThrow();
        assertEquals(List.of("AC", "CB"), affected.delivery().stream().map(leg -> leg.route().id()).toList());
    }

    @Test
    void processesEventsInTimeOrderAndRetriesDeferredMissionsWhenARouteOpens() {
        var graph = network();
        graph.setRouteAvailable("AC", false);
        var events = List.<GalaxyEvent>of(new GalaxyEvent.RouteStatus(3, "AB", true),
                new GalaxyEvent.RouteStatus(1, "AB", false));

        var result = simulation(graph).run(List.of(mission("cargo", "A", "B", 1)),
                List.of(ship("first", "A", 5)), events, Simulation.Replanning.LOCAL);

        assertEquals(List.of(1.0, 3.0), result.changes().stream().map(SimulationResult.Change::hour).toList());
        assertEquals(0, result.changes().get(0).assigned());
        assertEquals(1, result.changes().get(1).assigned());
        assertTrue(result.schedule().deferred().isEmpty());
    }

    @Test
    void recordsLossDuringTransitAndSchedulesAnUrgentRequestOnAnotherShip() {
        var events = List.<GalaxyEvent>of(new GalaxyEvent.ShipLoss(1, "first"),
                new GalaxyEvent.UrgentMission(2, mission("urgent", "D", "E", 8)));
        var result = simulation(network()).run(List.of(mission("cargo", "A", "B", 1)),
                List.of(ship("first", "A", 0), ship("second", "D", 0)), events,
                Simulation.Replanning.LOCAL);

        assertEquals(List.of("cargo"), result.changes().get(0).interrupted());
        assertEquals(Schedule.Reason.INTERRUPTED, result.schedule().deferred().get(0).reason());
        assertEquals("second", result.schedule().assignments().get(0).spacecraftId());
        assertEquals(2, result.schedule().assignments().get(0).departure());
    }

    @Test
    void productionDropTriggersASupplyMissionWithAnAbsoluteDeadline() {
        var donor = forecast("A", 100, 0, 0);
        var before = forecast("B", 30, 20, 20);
        var after = forecast("B", 30, 0, 20);
        var events = List.<GalaxyEvent>of(
                new GalaxyEvent.ProductionChange(0, "food", List.of(donor, before), 3, 4),
                new GalaxyEvent.ProductionChange(10, "food", List.of(donor, after), 3, 4));

        var result = simulation(network()).run(List.of(), List.of(ship("first", "A", 0)), events,
                Simulation.Replanning.LOCAL);

        assertEquals(0, result.changes().get(0).assigned());
        var delivery = result.schedule().assignments().get(0);
        assertEquals(30, delivery.mission().cargo(), 1e-9);
        assertEquals(46, delivery.mission().deadline());
        assertEquals(10, delivery.departure());
    }

    @Test
    void letsAnAlreadyDepartedLegFinishWhenTheNextLegCloses() {
        var graph = network();
        graph.setRouteAvailable("AB", false);
        addRoute(graph, "C", "D", 2);
        var events = List.<GalaxyEvent>of(new GalaxyEvent.RouteStatus(1, "CB", false),
                new GalaxyEvent.UrgentMission(2, mission("urgent", "C", "D", 8)));

        var result = simulation(graph).run(List.of(mission("cargo", "A", "B", 1)),
                List.of(ship("first", "A", 0)), events, Simulation.Replanning.LOCAL);

        assertEquals(List.of("cargo"), result.changes().get(0).interrupted());
        assertEquals(4, result.schedule().assignments().get(0).departure());
        assertEquals(6, result.schedule().assignments().get(0).arrival());
    }

    private static Simulation simulation(GalaxyGraph graph) {
        var routes = new RoutePlanner(graph);
        return new Simulation(graph, new MissionScheduler(routes, 0), new SupplyPlanner(routes, CostProfile.FASTEST));
    }

    private static GalaxyGraph network() {
        var graph = new GalaxyGraph();
        for (String id : List.of("A", "B", "C", "D", "E")) {
            graph.addLocation(new Location(id, Location.Kind.STATION, 0, 0, 0, null));
        }
        addRoute(graph, "A", "B", 2);
        addRoute(graph, "A", "C", 4);
        addRoute(graph, "C", "B", 4);
        addRoute(graph, "D", "E", 2);
        return graph;
    }

    private static void addRoute(GalaxyGraph graph, String from, String to, double time) {
        graph.addRoute(new Route(from + to, from, to, Route.Kind.STANDARD,
                1, time, 1, 0, 100, 1, true));
    }

    private static Mission mission(String id, String from, String to, int priority) {
        return new Mission(id, from, to, "food", 10, 30, priority, 0, 0);
    }

    private static Spacecraft ship(String id, String location, double available) {
        return new Spacecraft(id, location, 100, 100, 100, 1, available, 1, 1);
    }

    private static StockForecast forecast(String location, double amount, double production, double consumption) {
        return new StockForecast(new Stock(location, "food", amount, production, consumption, 0, 150), List.of());
    }
}
