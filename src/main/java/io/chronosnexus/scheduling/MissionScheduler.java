package io.chronosnexus.scheduling;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

import io.chronosnexus.routing.CostProfile;
import io.chronosnexus.routing.Itinerary;
import io.chronosnexus.routing.RoutePlanner;

import io.chronosnexus.scheduling.Schedule.Reason;

public final class MissionScheduler {
    private final RoutePlanner routes;
    private final CostProfile quickest;
    private final double delayFactor;

    public MissionScheduler(RoutePlanner routes, double delayFactor) {
        this.routes = Objects.requireNonNull(routes);
        this.delayFactor = delayFactor;
        quickest = new CostProfile(0, 1, 0, 0, 0, delayFactor, new CostProfile.Scales(1, 1, 1));
    }

    public Schedule schedule(List<Mission> missions, List<Spacecraft> fleet) {
        return schedule(missions, fleet, List.of());
    }

    public Schedule schedule(List<Mission> missions, List<Spacecraft> fleet,
            List<Schedule.Assignment> retained) {
        return schedule(missions, fleet, retained, assignment -> true, assignment -> { });
    }

    public Schedule schedule(List<Mission> missions, List<Spacecraft> fleet, List<Schedule.Assignment> retained,
            Predicate<Schedule.Assignment> canReserveCargo, Consumer<Schedule.Assignment> reserveCargo) {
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
            for (Spacecraft ship : ships.values()) {
                var attempt = tryMission(mission, ship, calendar);
                if (attempt.assignment() == null) {
                    if (attempt.reason().compareTo(reason) > 0) {
                        reason = attempt.reason();
                    }
                } else if (!canReserveCargo.test(attempt.assignment())) {
                    reason = Reason.INVENTORY;
                } else if (best == null || better(attempt.assignment(), ship, best, chosen)) {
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

    private Attempt tryMission(Mission mission, Spacecraft ship, RouteCalendar calendar) {
        if (mission.cargo() > ship.cargoCapacity()) {
            return new Attempt(null, Reason.CARGO_CAPACITY);
        }
        var reposition = routes.findRoute(ship.location(), mission.from(), quickest, ship.fuel());
        if (reposition.isEmpty()) {
            return new Attempt(null, Reason.NO_ROUTE_WITHIN_FUEL);
        }

        Itinerary empty = reposition.orElseThrow();
        var delivery = routes.findRoute(mission.from(), mission.to(), quickest,
                ship.fuel() - empty.fuelUsed(), mission.cargo());
        if (delivery.isEmpty()) {
            return new Attempt(null, Reason.NO_ROUTE_WITHIN_FUEL);
        }

        Itinerary loaded = delivery.orElseThrow();
        if (reliability(empty, reliability(loaded, ship.reliability())) < mission.minimumReliability()) {
            return new Attempt(null, Reason.RELIABILITY);
        }
        var repositioning = calendar.plan(empty, ship.availableAt(), 0, ship.speed(), delayFactor);
        double ready = arrivalAt(repositioning, ship.availableAt());
        var legs = calendar.plan(loaded, ready, mission.cargo(), ship.speed(), delayFactor);
        double arrival = arrivalAt(legs, ready);
        if (!Double.isFinite(arrival) || arrival > mission.deadline()) {
            return new Attempt(null, Reason.DEADLINE);
        }

        double departure = legs.isEmpty() ? ready : legs.get(0).departure();
        var assignment = new Schedule.Assignment(mission, ship.id(), departure, arrival,
                empty.fuelUsed() + loaded.fuelUsed(), repositioning, legs);
        return new Attempt(assignment, null);
    }

    private static double reliability(Itinerary itinerary, double probability) {
        for (var route : itinerary.routes()) {
            probability *= route.reliability();
        }
        return probability;
    }

    private static double arrivalAt(List<TravelLeg> legs, double start) {
        return legs.isEmpty() ? start : legs.get(legs.size() - 1).arrival();
    }

    private static boolean better(Schedule.Assignment first, Spacecraft ship,
            Schedule.Assignment second, Spacecraft other) {
        int time = Double.compare(first.arrival(), second.arrival());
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
                ship.reliability(), ship.operatingCost());
    }

    private record Attempt(Schedule.Assignment assignment, Reason reason) {
    }
}
