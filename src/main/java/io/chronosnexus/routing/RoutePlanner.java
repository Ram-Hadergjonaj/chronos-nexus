package io.chronosnexus.routing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.graph.Route;

public final class RoutePlanner {
    private final GalaxyGraph graph;

    public RoutePlanner(GalaxyGraph graph) {
        this.graph = Objects.requireNonNull(graph);
    }

    public Optional<Itinerary> fastestRoute(String fromId, String toId) {
        if (graph.findLocation(fromId).isEmpty() || graph.findLocation(toId).isEmpty()) {
            throw new IllegalArgumentException("Both locations must exist");
        }

        Map<String, State> best = new HashMap<>();
        var queue = new PriorityQueue<>(Comparator.comparingDouble(State::cost));
        var start = new State(fromId, 0, null, null);
        best.put(fromId, start);
        queue.add(start);

        while (!queue.isEmpty()) {
            var current = queue.remove();
            if (best.get(current.location()) != current) {
                continue;
            }
            if (current.location().equals(toId)) {
                return Optional.of(buildItinerary(current));
            }

            for (Route route : graph.outgoingRoutes(current.location())) {
                if (!route.available()) {
                    continue;
                }
                double cost = current.cost() + route.travelTime();
                var previousBest = best.get(route.toId());
                if (previousBest == null || cost < previousBest.cost()) {
                    var next = new State(route.toId(), cost, route, current);
                    best.put(route.toId(), next);
                    queue.add(next);
                }
            }
        }
        return Optional.empty();
    }

    private static Itinerary buildItinerary(State destination) {
        var routes = new ArrayList<Route>();
        for (var state = destination; state.incoming() != null; state = state.previous()) {
            routes.add(state.incoming());
        }
        Collections.reverse(routes);
        return new Itinerary(routes, destination.cost());
    }

    private record State(String location, double cost, Route incoming, State previous) {
    }
}
