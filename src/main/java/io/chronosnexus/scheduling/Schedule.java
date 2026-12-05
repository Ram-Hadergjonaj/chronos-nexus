package io.chronosnexus.scheduling;

import java.util.List;

public record Schedule(List<Assignment> assignments, List<Deferred> deferred) {
    public Schedule {
        assignments = List.copyOf(assignments);
        deferred = List.copyOf(deferred);
    }

    public record Assignment(Mission mission, String spacecraftId, double departure,
            double arrival, double fuelUsed, List<TravelLeg> repositioning, List<TravelLeg> delivery) {
        public Assignment {
            repositioning = List.copyOf(repositioning);
            delivery = List.copyOf(delivery);
        }
    }

    public record Deferred(Mission mission, Reason reason) {
    }

    public enum Reason {
        NO_SPACECRAFT, CAPABILITY, CARGO_CAPACITY, NO_ROUTE_WITHIN_FUEL, RELIABILITY, DEADLINE, INVENTORY, INTERRUPTED, DEFERRED_BY_PLAN
    }
}
