package io.chronosnexus.routing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.graph.Route;

public final class RoutePlanner {
    private final GalaxyGraph graph;
    private long expanded;
    private long states;
    private long routeCandidates;
    private long pruned;

    public record SearchStats(long expanded, long states, long candidates, long pruned) {
    }

    public SearchStats searchStats() {
        return new SearchStats(expanded, states, routeCandidates, pruned);
    }

    public RoutePlanner(GalaxyGraph graph) {
        this.graph = Objects.requireNonNull(graph);
    }

    public Optional<Itinerary> fastestRoute(String fromId, String toId) {
        return findRoute(fromId, toId, CostProfile.FASTEST, Double.POSITIVE_INFINITY);
    }

    public Optional<Itinerary> findRoute(String fromId, String toId, CostProfile profile, double maxFuel) {
        return findRoute(fromId, toId, profile, maxFuel, 0);
    }

    public Optional<Itinerary> findRoute(String fromId, String toId, CostProfile profile, double maxFuel,
            double cargo) {
        if (graph.findLocation(fromId).isEmpty() || graph.findLocation(toId).isEmpty()) {
            throw new IllegalArgumentException("Both locations must exist");
        }
        Objects.requireNonNull(profile, "profile");
        if (Double.isNaN(maxFuel) || maxFuel < 0) {
            throw new IllegalArgumentException("Fuel budget must be nonnegative");
        }
        if (!Double.isFinite(cargo) || cargo < 0) {
            throw new IllegalArgumentException("Cargo must be finite and nonnegative");
        }

        boolean limitedFuel = Double.isFinite(maxFuel);
        Map<String, List<State>> best = new HashMap<>();
        var queue = new PriorityQueue<>(Comparator.comparingDouble(State::cost));
        var start = new State(fromId, 0, 0, null, null);
        best.put(fromId, new ArrayList<>(List.of(start)));
        queue.add(start);

        while (!queue.isEmpty()) {
            var current = queue.remove();
            states++;
            if (best.get(current.location()).stream().noneMatch(state -> state == current)) {
                continue;
            }
            if (current.location().equals(toId)) {
                return Optional.of(buildItinerary(current));
            }

            expanded++;
            for (Route route : graph.outgoingRoutes(current.location())) {
                routeCandidates++;
                if (!route.available() || cargo > route.capacity()) {
                    pruned++;
                    continue;
                }
                double fuel = current.fuel() + route.fuelCost();
                if (fuel > maxFuel) {
                    pruned++;
                    continue;
                }
                double cost = current.cost() + profile.cost(route);
                if (!Double.isFinite(cost)) {
                    throw new ArithmeticException("Itinerary cost is too large");
                }
                var next = new State(route.toId(), cost, fuel, route, current);
                var candidates = best.computeIfAbsent(route.toId(), id -> new ArrayList<>());
                if (keep(next, candidates, limitedFuel)) {
                    queue.add(next);
                } else {
                    pruned++;
                }
            }
        }
        return Optional.empty();
    }

    private static boolean keep(State next, List<State> candidates, boolean limitedFuel) {
        for (State candidate : candidates) {
            if (dominates(candidate, next, limitedFuel)) {
                return false;
            }
        }
        candidates.removeIf(candidate -> dominates(next, candidate, limitedFuel));
        candidates.add(next);
        return true;
    }

    // The same suffix is feasible from a state that has used no more fuel.
    private static boolean dominates(State first, State second, boolean limitedFuel) {
        return first.cost() <= second.cost() && (!limitedFuel || first.fuel() <= second.fuel());
    }

    private static Itinerary buildItinerary(State destination) {
        var routes = new ArrayList<Route>();
        for (var state = destination; state.incoming() != null; state = state.previous()) {
            routes.add(state.incoming());
        }
        Collections.reverse(routes);
        return new Itinerary(routes, destination.cost());
    }

    private record State(String location, double cost, double fuel, Route incoming, State previous) {
    }
}
