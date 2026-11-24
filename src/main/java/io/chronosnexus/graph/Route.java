package io.chronosnexus.graph;

import java.util.Objects;

public record Route(
        String id,
        String fromId,
        String toId,
        Kind kind,
        double distance,
        double travelTime,
        double fuelCost,
        double risk,
        double capacity,
        double reliability,
        boolean available,
        double delayMargin) {
    public enum Kind { STANDARD, WORMHOLE }

    public Route {
        if (id == null || id.isBlank() || fromId == null || fromId.isBlank()
                || toId == null || toId.isBlank()) {
            throw new IllegalArgumentException("Route and endpoint IDs must not be blank");
        }
        Objects.requireNonNull(kind, "kind");
        requireNonnegative(distance, "distance");
        requireNonnegative(travelTime, "travelTime");
        requireNonnegative(delayMargin, "delayMargin");
        requireNonnegative(fuelCost, "fuelCost");
        requireNonnegative(risk, "risk");
        requireNonnegative(capacity, "capacity");
        requireNonnegative(reliability, "reliability");
        if (risk > 1 || reliability > 1) {
            throw new IllegalArgumentException("Risk and reliability must be in [0, 1]");
        }
    }

    public Route(String id, String fromId, String toId, Kind kind, double distance,
            double travelTime, double fuelCost, double risk, double capacity,
            double reliability, boolean available) {
        this(id, fromId, toId, kind, distance, travelTime, fuelCost, risk, capacity,
                reliability, available, 0);
    }

    private static void requireNonnegative(double value, String field) {
        if (!Double.isFinite(value) || value < 0) {
            throw new IllegalArgumentException(field + " must be finite and nonnegative");
        }
    }

    Route withAvailability(boolean available) {
        return new Route(id, fromId, toId, kind, distance, travelTime, fuelCost,
                risk, capacity, reliability, available, delayMargin);
    }
}
