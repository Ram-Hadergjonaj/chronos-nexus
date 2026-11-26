package io.chronosnexus.scheduling;

public record Spacecraft(String id, String location, double cargoCapacity, double fuelCapacity,
        double fuel, double speed, double availableAt, double reliability, double operatingCost) {
    public Spacecraft {
        requireId(id);
        requireId(location);
        for (double value : new double[] {cargoCapacity, fuelCapacity, fuel, speed,
                availableAt, reliability, operatingCost}) {
            requireAmount(value);
        }
        if (fuel > fuelCapacity || speed == 0 || reliability > 1) {
            throw new IllegalArgumentException("Invalid spacecraft limits");
        }
    }

    static void requireAmount(double value) {
        if (!Double.isFinite(value) || value < 0) {
            throw new IllegalArgumentException("Values must be finite and nonnegative");
        }
    }

    static void requireId(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("An ID is required");
        }
    }
}
