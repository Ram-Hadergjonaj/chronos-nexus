package io.chronosnexus.scheduling;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleBiFunction;

import io.chronosnexus.graph.Route;

import io.chronosnexus.routing.RoutePlanner.Attempt;
import io.chronosnexus.routing.RoutePlanner;

import io.chronosnexus.scheduling.Schedule.Reason;

public final class MissionScheduler {
    private final RoutePlanner routes;
    private final double delayFactor;

    public MissionScheduler(RoutePlanner routes, double delayFactor) {
        this.routes = Objects.requireNonNull(routes);
        this.delayFactor = delayFactor;
        if (!Double.isFinite(delayFactor) || delayFactor < 0) {
            throw new IllegalArgumentException("Delay factor must be finite and nonnegative");
        }
    }

    public Schedule schedule(List<Mission> missions, List<Spacecraft> fleet) {
        return schedule(missions, fleet, List.of());
    }

    public Schedule schedule(List<Mission> missions, List<Spacecraft> fleet,
            List<Schedule.Assignment> retained) {
        return scheduleWithStableChecks(missions, fleet, retained, assignment -> true, assignment -> { }, plan -> List.of());
    }

    public Schedule schedule(List<Mission> missions, List<Spacecraft> fleet, List<Schedule.Assignment> retained,
            Predicate<Schedule.Assignment> canReserveCargo, Consumer<Schedule.Assignment> reserveCargo) {
        return schedule(missions, fleet, retained, canReserveCargo, reserveCargo, plan -> List.of());
    }

    public Schedule schedule(List<Mission> missions, List<Spacecraft> fleet, List<Schedule.Assignment> retained,
            Predicate<Schedule.Assignment> canReserveCargo, Consumer<Schedule.Assignment> reserveCargo,
            Function<Schedule.Assignment, List<Double>> pickupHours) {
        return schedule(missions, fleet, retained, canReserveCargo, reserveCargo, pickupHours, false);
    }

    // Candidate checks must give the same answer regardless of the order of spacecraft.
    public Schedule scheduleWithStableChecks(List<Mission> missions, List<Spacecraft> fleet,
            List<Schedule.Assignment> retained, Predicate<Schedule.Assignment> canReserveCargo,
            Consumer<Schedule.Assignment> reserveCargo, Function<Schedule.Assignment, List<Double>> pickupHours) {
        return schedule(missions, fleet, retained, canReserveCargo, reserveCargo, pickupHours, true);
    }

    private Schedule schedule(List<Mission> missions, List<Spacecraft> fleet, List<Schedule.Assignment> retained,
            Predicate<Schedule.Assignment> canReserveCargo, Consumer<Schedule.Assignment> reserveCargo,
            Function<Schedule.Assignment, List<Double>> pickupHours, boolean preferEarliest) {
        var ordered = new ArrayList<>(missions);
        ordered.sort(Comparator.comparingInt(Mission::priority).reversed()
                .thenComparingDouble(Mission::deadline)
                .thenComparing(Comparator.comparingInt(Mission::importance).reversed())
                .thenComparing(Mission::id));
        var ships = new LinkedHashMap<String, Spacecraft>();
        for (Spacecraft ship : fleet) {
            if (ships.putIfAbsent(ship.id(), ship) != null) {
                throw new IllegalArgumentException("Duplicate spacecraft: " + ship.id());
            }
        }

        var ids = new HashSet<String>();
        var calendar = new RouteCalendar();
        for (var assignment : retained) {
            calendar.reserve(assignment.delivery(), assignment.mission().cargo());
        }
        var assigned = new ArrayList<Schedule.Assignment>();
        var deferred = new ArrayList<Schedule.Deferred>();
        for (Mission mission : ordered) {
            if (!ids.add(mission.id())) {
                throw new IllegalArgumentException("Duplicate mission: " + mission.id());
            }
            Schedule.Assignment best = null;
            Spacecraft chosen = null;
            Reason reason = Reason.NO_SPACECRAFT;
            var preferred = preferEarliest && ships.size() > 1 ? mostPromising(mission, ships.values()) : null;
            var remaining = ships.values().iterator();
            Spacecraft first = preferred;
            while (first != null || remaining.hasNext()) {
                Spacecraft ship;
                if (first != null) {
                    ship = first;
                    first = null;
                } else {
                    ship = remaining.next();
                    if (ship == preferred) {
                        continue;
                    }
                }
                if (best != null && !better(routes.earliestPossibleArrival(mission, ship), ship, best, chosen)) {
                    continue;
                }
                var attempt = tryMission(mission, ship, calendar, canReserveCargo, pickupHours);
                if (attempt.assignment() == null) {
                    if (attempt.reason().compareTo(reason) > 0) {
                        reason = attempt.reason();
                    }
                } else if (best == null || better(attempt.assignment().arrival(), ship, best, chosen)) {
                    best = attempt.assignment();
                    chosen = ship;
                }
            }
            if (best == null) {
                deferred.add(new Schedule.Deferred(mission, reason));
                continue;
            }
            reserveCargo.accept(best);
            calendar.reserve(best.delivery(), mission.cargo());
            assigned.add(best);
            ships.put(chosen.id(), afterMission(chosen, best));
        }
        return new Schedule(assigned, deferred);
    }

    private Spacecraft mostPromising(Mission mission, Iterable<Spacecraft> fleet) {
        Spacecraft first = null;
        double earliest = Double.POSITIVE_INFINITY;
        for (Spacecraft ship : fleet) {
            if (mission.cargo() > ship.cargoCapacity()
                    || !ship.capabilities().containsAll(mission.requiredCapabilities())) {
                continue;
            }
            double arrival = routes.earliestPossibleArrival(mission, ship);
            if (first == null || better(arrival, ship, earliest, first)) {
                first = ship;
                earliest = arrival;
            }
        }
        return first;
    }

    private Attempt tryMission(Mission mission, Spacecraft ship, RouteCalendar calendar,
            Predicate<Schedule.Assignment> canReserveCargo, Function<Schedule.Assignment, List<Double>> pickupHours) {
        if (!ship.capabilities().containsAll(mission.requiredCapabilities())) {
            return new Attempt(null, Reason.CAPABILITY);
        }
        if (mission.cargo() > ship.cargoCapacity()) {
            return new Attempt(null, Reason.CARGO_CAPACITY);
        }
        ToDoubleBiFunction<Route, Double> departure = (route, hour) -> calendar.nextDeparture(
                route.id(), hour, (route.travelTime() + delayFactor * route.delayMargin()) / ship.speed(),
                route.capacity(), mission.cargo());
        var first = routes.missionRoute(mission, ship, delayFactor, departure);
        if (first.assignment() == null || canReserveCargo.test(first.assignment())) {
            return first;
        }
        for (double hour : pickupHours.apply(first.assignment())) {
            var delayed = routes.missionRoute(mission, ship, delayFactor, departure, hour);
            if (delayed.assignment() != null && canReserveCargo.test(delayed.assignment())) {
                return delayed;
            }
        }
        return new Attempt(null, Reason.INVENTORY);
    }

    private static boolean better(double arrival, Spacecraft ship,
            Schedule.Assignment second, Spacecraft other) {
        return better(arrival, ship, second.arrival(), other);
    }

    private static boolean better(double arrival, Spacecraft ship, double otherArrival, Spacecraft other) {
        int time = Double.compare(arrival, otherArrival);
        if (time != 0) {
            return time < 0;
        }
        int cost = Double.compare(ship.operatingCost(), other.operatingCost());
        return cost < 0 || (cost == 0 && ship.id().compareTo(other.id()) < 0);
    }

    private static Spacecraft afterMission(Spacecraft ship, Schedule.Assignment assignment) {
        double remaining = ship.fuel() - assignment.fuelUsed();
        return new Spacecraft(ship.id(), assignment.mission().to(), ship.cargoCapacity(),
                ship.fuelCapacity(), Math.max(0, remaining), ship.speed(), assignment.arrival(),
                ship.reliability(), ship.operatingCost(), ship.capabilities());
    }
}
