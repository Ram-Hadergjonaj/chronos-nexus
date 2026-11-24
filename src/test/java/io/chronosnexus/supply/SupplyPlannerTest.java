package io.chronosnexus.supply;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.graph.Location;
import io.chronosnexus.graph.Route;
import io.chronosnexus.routing.CostProfile;
import io.chronosnexus.routing.RoutePlanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupplyPlannerTest {
    private final GalaxyGraph graph = new GalaxyGraph();

    @Test
    void protectsDonorReserveAndServesTheEarliestShortageFirst() {
        addRoute("D", "A", 24, 100, 0);
        addRoute("D", "B", 24, 100, 0);
        var donor = stock("D", 85, 5, 0, 10, 100);
        var lessUrgent = stock("B", 50, 0, 10, 10, 100);
        var urgent = stock("A", 40, 0, 10, 10, 100);

        var missions = planner(CostProfile.FASTEST).plan(List.of(donor, lessUrgent, urgent), 10);

        assertEquals(2, missions.size());
        assertEquals("A", missions.get(0).to());
        assertEquals(70, missions.get(0).amount());
        assertEquals(5, missions.get(1).amount());
        assertEquals(10, donor.stock().amount() - missions.get(0).amount() - missions.get(1).amount());
    }

    @Test
    void splitsAShipmentByRouteAndStorageCapacity() {
        addRoute("D", "A", 24, 15, 0);
        addRoute("E", "A", 24, 40, 0);
        var receiver = new StockForecast(new Stock("A", "food", 20, 0, 10, 0, 40),
                List.of(new ReservedDelivery(1, 10)));
        var first = stock("D", 25, 0, 0, 0, 100);
        var second = stock("E", 20, 0, 0, 10, 100);

        var missions = planner(CostProfile.FASTEST).plan(List.of(receiver, first, second), 6);

        assertEquals(2, missions.size());
        assertEquals(List.of(15.0, 5.0), missions.stream().map(SupplyMission::amount).toList());
        for (SupplyMission mission : missions) {
            receiver = receiver.reserve(new ReservedDelivery(mission.arrivalDay(), mission.amount()));
        }
        assertEquals(40, receiver.amountAt(1));
    }

    @Test
    void prefersLowerRiskButRejectsLateArrivals() {
        addRoute("D", "A", 24, 100, 0.8);
        addRoute("E", "A", 24, 100, 0.1);
        addRoute("F", "A", 72, 100, 0);
        var receiver = stock("A", 20, 0, 10, 0, 100);
        var risk = new CostProfile(0, 0, 0, 1, 0, 0, new CostProfile.Scales(1, 1, 1));
        var late = stock("F", 100, 0, 0, 0, 100);

        assertTrue(planner(risk).plan(List.of(receiver, late), 5).isEmpty());
        var missions = planner(risk).plan(List.of(receiver, late,
                stock("D", 100, 0, 0, 0, 100), stock("E", 100, 0, 0, 0, 100)), 5);

        assertEquals(1, missions.size());
        assertEquals("E", missions.get(0).from());
        assertEquals(30, missions.get(0).amount());
    }

    private void addRoute(String from, String to, double hours, double capacity, double risk) {
        for (String id : List.of(from, to)) {
            if (graph.findLocation(id).isEmpty()) {
                graph.addLocation(new Location(id, Location.Kind.STATION, 0, 0, 0, null));
            }
        }
        graph.addRoute(new Route(from + to, from, to, Route.Kind.STANDARD, 1, hours,
                1, risk, capacity, 1, true));
    }

    private SupplyPlanner planner(CostProfile profile) {
        return new SupplyPlanner(new RoutePlanner(graph), profile);
    }

    private static StockForecast stock(String location, double amount, double production,
            double consumption, double reserve, double capacity) {
        return new StockForecast(new Stock(location, "food", amount, production, consumption,
                reserve, capacity), List.of());
    }
}
