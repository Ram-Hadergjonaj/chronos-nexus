package io.chronosnexus.graph;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GalaxyGraphTest {
    private GalaxyGraph graph;

    @BeforeEach
    void setUp() {
        graph = new GalaxyGraph();
        graph.addLocation(new Location("A", Location.Kind.PLANET, 0, 0, 0,
                new Location.PlanetData(100, Map.of("food", 10.0), Map.of("food", 12.0),
                        Map.of("food", 200.0), 2, 1, 3)));
        graph.addLocation(new Location("B", Location.Kind.COLONY, 1, 2, 3, null));
        graph.addLocation(new Location("C", Location.Kind.STATION, 2, 3, 4, null));
    }

    @Test
    void listsOnlyOutgoingRoutesAndResolvesTheirDestinations() {
        var ab = route("AB", "A", "B", Route.Kind.STANDARD);
        var ac = route("AC", "A", "C", Route.Kind.STANDARD);
        var ca = route("CA", "C", "A", Route.Kind.STANDARD);
        graph.addRoute(ab);
        graph.addRoute(ac);
        graph.addRoute(ca);

        var outgoing = graph.outgoingRoutes("A");
        assertEquals(List.of(ab, ac), outgoing);
        assertEquals(List.of(Location.Kind.COLONY, Location.Kind.STATION),
                outgoing.stream().map(r -> graph.findLocation(r.toId()).orElseThrow().kind()).toList());
        assertEquals(List.of(), graph.outgoingRoutes("B"));
        assertEquals(List.of(ca), graph.outgoingRoutes("C"));
    }

    @Test
    void togglesOneParallelRouteById() {
        var standard = route("AB", "A", "B", Route.Kind.STANDARD);
        var wormhole = route("W", "A", "B", Route.Kind.WORMHOLE);
        graph.addRoute(standard);
        graph.addRoute(wormhole);
        assertEquals(List.of(standard, wormhole), graph.outgoingRoutes("A"));

        graph.setRouteAvailable("W", false);
        assertFalse(graph.findRoute("W").orElseThrow().available());
        assertEquals(List.of(standard), graph.outgoingRoutes("A").stream().filter(Route::available).toList());

        graph.setRouteAvailable("W", true);
        assertEquals(List.of(standard, wormhole), graph.outgoingRoutes("A"));
    }

    @Test
    void outgoingSnapshotsKeepTheirOrderAndAvailabilityAfterUpdates() {
        var empty = graph.outgoingRoutes("A");
        var first = route("AB", "A", "B", Route.Kind.STANDARD);
        var second = route("W", "A", "B", Route.Kind.WORMHOLE);
        graph.addRoute(first);
        var one = graph.outgoingRoutes("A");
        graph.addRoute(second);
        var both = graph.outgoingRoutes("A");
        graph.setRouteAvailable("AB", false);
        var blocked = graph.outgoingRoutes("A");
        graph.setRouteAvailable("AB", true);

        assertEquals(List.of(), empty);
        assertEquals(List.of(first), one);
        assertEquals(List.of(first, second), both);
        assertEquals(List.of(first.withAvailability(false), second), blocked);
        assertEquals(both, graph.outgoingRoutes("A"));
        assertThrows(UnsupportedOperationException.class, () -> both.remove(0));
        assertThrows(NoSuchElementException.class, () -> graph.outgoingRoutes(null));
    }

    @Test
    void rejectsDuplicatesAndUnknownEndpointsWithoutAddingRoutes() {
        var ab = route("AB", "A", "B", Route.Kind.STANDARD);
        graph.addRoute(ab);
        assertThrows(IllegalArgumentException.class,
                () -> graph.addLocation(new Location("A", Location.Kind.STATION, 0, 0, 0, null)));
        assertThrows(IllegalArgumentException.class,
                () -> graph.addRoute(route("AB", "A", "C", Route.Kind.STANDARD)));
        assertThrows(IllegalArgumentException.class,
                () -> graph.addRoute(route("AX", "A", "X", Route.Kind.STANDARD)));
        assertThrows(IllegalArgumentException.class,
                () -> graph.addRoute(route("XA", "X", "A", Route.Kind.STANDARD)));
        assertThrows(NoSuchElementException.class, () -> graph.setRouteAvailable("AX", false));
        assertThrows(NoSuchElementException.class, () -> graph.outgoingRoutes("X"));
        assertEquals(List.of(ab), graph.outgoingRoutes("A"));
    }

    private static Route route(String id, String from, String to, Route.Kind kind) {
        return new Route(id, from, to, kind, 15, 10, 25, 0.10, 500, 0.97, true);
    }
}
