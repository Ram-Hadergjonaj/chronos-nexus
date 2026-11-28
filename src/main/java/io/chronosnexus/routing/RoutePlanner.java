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
import java.util.function.ToDoubleBiFunction;

import io.chronosnexus.scheduling.Mission;
import io.chronosnexus.scheduling.Schedule;
import io.chronosnexus.scheduling.Spacecraft;
import io.chronosnexus.scheduling.TravelLeg;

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

    public double earliestPossibleArrival(Mission mission, Spacecraft ship) {
        double arrival = ship.availableAt();
        double minimumLeg = graph.minimumTravelTime() / ship.speed();
        if (!ship.location().equals(mission.from())) {
            arrival += minimumLeg;
        }
        if (!mission.from().equals(mission.to())) {
            arrival += minimumLeg;
        }
        return arrival;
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

    public record Attempt(Schedule.Assignment assignment, Schedule.Reason reason) {
    }

    private record Position(String location, boolean loaded) {
    }

    private static final class Label {
        final Position position;
        final double hour;
        final double fuel;
        final double reliability;
        final Label previous;
        final TravelLeg leg;
        boolean active = true;

        Label(Position position, double hour, double fuel, double reliability, Label previous, TravelLeg leg) {
            this.position = position;
            this.hour = hour;
            this.fuel = fuel;
            this.reliability = reliability;
            this.previous = previous;
            this.leg = leg;
        }

        boolean dominates(double otherHour, double otherFuel, double otherReliability) {
            return hour <= otherHour && fuel <= otherFuel && reliability >= otherReliability;
        }
    }

    public Attempt missionRoute(Mission mission, Spacecraft ship, double delayFactor,
            ToDoubleBiFunction<Route, Double> loadedDeparture) {
        return missionRoute(mission, ship, delayFactor, loadedDeparture, 0);
    }

    public Attempt missionRoute(Mission mission, Spacecraft ship, double delayFactor,
            ToDoubleBiFunction<Route, Double> loadedDeparture, double pickupHour) {
        boolean startsLoaded = ship.location().equals(mission.from());
        var start = new Label(new Position(ship.location(), startsLoaded),
                startsLoaded ? Math.max(ship.availableAt(), pickupHour) : ship.availableAt(), 0, ship.reliability(), null, null);
        var queue = new PriorityQueue<>(Comparator.comparingDouble((Label label) -> label.hour)
                .thenComparingDouble(label -> label.fuel));
        var labels = new HashMap<Position, List<Label>>();
        queue.add(start);
        labels.put(start.position, new ArrayList<>(List.of(start)));
        var reason = Schedule.Reason.NO_ROUTE_WITHIN_FUEL;
        while (!queue.isEmpty()) {
            var current = queue.remove();
            states++;
            if (!current.active) {
                continue;
            }
            boolean loaded = current.position.loaded();
            if (loaded && current.position.location().equals(mission.to())) {
                if (current.reliability < mission.minimumReliability()) {
                    reason = Schedule.Reason.RELIABILITY;
                    continue;
                }
                if (current.hour > mission.deadline()) {
                    return new Attempt(null, Schedule.Reason.DEADLINE);
                }
                return new Attempt(assignment(mission, ship, current), null);
            }
            expanded++;
            for (Route route : graph.outgoingRoutes(current.position.location())) {
                routeCandidates++;
                double fuel = current.fuel + route.fuelCost();
                if (!route.available() || fuel > ship.fuel() || (loaded && mission.cargo() > route.capacity())) {
                    pruned++;
                    continue;
                }
                double departure = loaded ? loadedDeparture.applyAsDouble(route, current.hour) : current.hour;
                double arrival = departure + (route.travelTime() + delayFactor * route.delayMargin()) / ship.speed();
                if (!Double.isFinite(arrival)) {
                    pruned++;
                    continue;
                }
                var position = new Position(route.toId(), loaded || route.toId().equals(mission.from()));
                double ready = !loaded && position.loaded() ? Math.max(arrival, pickupHour) : arrival;
                double reliability = current.reliability * route.reliability();
                var candidates = labels.computeIfAbsent(position, key -> new ArrayList<>());
                if (isDominated(candidates, ready, fuel, reliability)) {
                    pruned++;
                    continue;
                }
                var next = new Label(position, ready, fuel, reliability,
                        current, new TravelLeg(route, departure, arrival));
                candidates.removeIf(label -> {
                    if (next.dominates(label.hour, label.fuel, label.reliability)) {
                        label.active = false;
                        return true;
                    }
                    return false;
                });
                candidates.add(next);
                queue.add(next);
            }
        }
        return new Attempt(null, reason);
    }

    private static boolean isDominated(List<Label> candidates, double hour, double fuel, double reliability) {
        for (int i = 0; i < candidates.size(); i++) {
            if (candidates.get(i).dominates(hour, fuel, reliability)) {
                return true;
            }
        }
        return false;
    }

    private static Schedule.Assignment assignment(Mission mission, Spacecraft ship, Label end) {
        var empty = new ArrayList<TravelLeg>();
        var delivery = new ArrayList<TravelLeg>();
        for (Label label = end; label.previous != null; label = label.previous) {
            (label.previous.position.loaded() ? delivery : empty).add(label.leg);
        }
        Collections.reverse(empty);
        Collections.reverse(delivery);
        double departure = delivery.isEmpty() ? end.hour : delivery.get(0).departure();
        return new Schedule.Assignment(mission, ship.id(), departure, end.hour, end.fuel, empty, delivery);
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
