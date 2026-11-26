package io.chronosnexus.scheduling;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import io.chronosnexus.routing.Itinerary;

final class RouteCalendar {
    private final Map<String, List<Reservation>> reservations = new HashMap<>();
    private final Map<String, Double> lastArrival = new HashMap<>();

    List<TravelLeg> plan(Itinerary itinerary, double start, double cargo, double speed, double delayFactor) {
        var legs = new ArrayList<TravelLeg>();
        for (var route : itinerary.routes()) {
            double duration = (route.travelTime() + delayFactor * route.delayMargin()) / speed;
            double departure = nextDeparture(route.id(), start, duration, route.capacity(), cargo);
            start = departure + duration;
            legs.add(new TravelLeg(route, departure, start));
        }
        return List.copyOf(legs);
    }

    void reserve(List<TravelLeg> legs, double cargo) {
        if (cargo == 0) {
            return;
        }
        for (TravelLeg leg : legs) {
            if (leg.departure() < leg.arrival()) {
                reservations.computeIfAbsent(leg.route().id(), id -> new ArrayList<>())
                        .add(new Reservation(leg.departure(), leg.arrival(), cargo));
                lastArrival.merge(leg.route().id(), leg.arrival(), Math::max);
            }
        }
    }

    private double nextDeparture(String routeId, double start, double duration, double capacity, double cargo) {
        if (cargo == 0 || duration == 0 || start >= lastArrival.getOrDefault(routeId, 0.0)) {
            return start;
        }
        var booked = reservations.getOrDefault(routeId, List.of());
        while (true) {
            double end = start + duration;
            double next = Double.POSITIVE_INFINITY;
            var changes = new TreeMap<Double, Double>();
            for (Reservation booking : booked) {
                if (booking.start() < end && start < booking.end()) {
                    changes.merge(Math.max(start, booking.start()), booking.cargo(), Double::sum);
                    changes.merge(booking.end(), -booking.cargo(), Double::sum);
                    next = Math.min(next, booking.end());
                }
            }

            double used = cargo;
            for (double change : changes.values()) {
                used += change;
                if (used > capacity) {
                    break;
                }
            }
            if (used <= capacity) {
                return start;
            }
            start = next;
        }
    }

    private record Reservation(double start, double end, double cargo) {
    }
}
