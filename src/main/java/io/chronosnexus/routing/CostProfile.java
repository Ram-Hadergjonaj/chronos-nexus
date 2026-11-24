package io.chronosnexus.routing;

import java.util.Objects;

import io.chronosnexus.graph.Route;

public record CostProfile(
        double distanceWeight,
        double timeWeight,
        double fuelWeight,
        double riskWeight,
        double reliabilityWeight,
        double delayFactor,
        Scales scales) {
    public static final CostProfile FASTEST = new CostProfile(0, 1, 0, 0, 0, 0, new Scales(1, 1, 1));

    public CostProfile {
        checkWeight(distanceWeight);
        checkWeight(timeWeight);
        checkWeight(fuelWeight);
        checkWeight(riskWeight);
        checkWeight(reliabilityWeight);
        checkWeight(delayFactor);
        Objects.requireNonNull(scales, "scales");
    }

    public double cost(Route route) {
        double cost = scaledCost(distanceWeight, route.distance(), scales.distance())
                + scaledCost(timeWeight, route.travelTime(), scales.time())
                + scaledCost(timeWeight, delayFactor * route.delayMargin(), scales.time())
                + scaledCost(fuelWeight, route.fuelCost(), scales.fuel())
                + riskWeight * route.risk()
                + reliabilityWeight * (1 - route.reliability());
        if (!Double.isFinite(cost)) {
            throw new ArithmeticException("Route cost is too large: " + route.id());
        }
        return cost;
    }

    private static double scaledCost(double weight, double value, double scale) {
        return weight == 0 ? 0 : weight * (value / scale);
    }

    private static void checkWeight(double weight) {
        if (!Double.isFinite(weight) || weight < 0) {
            throw new IllegalArgumentException("Weights and delay factor must be finite and nonnegative");
        }
    }

    public record Scales(double distance, double time, double fuel) {
        public Scales {
            checkScale(distance);
            checkScale(time);
            checkScale(fuel);
        }

        private static void checkScale(double scale) {
            if (!Double.isFinite(scale) || scale <= 0) {
                throw new IllegalArgumentException("Scales must be finite and positive");
            }
        }
    }
}
