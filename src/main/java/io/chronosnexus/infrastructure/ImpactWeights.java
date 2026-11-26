package io.chronosnexus.infrastructure;

public record ImpactWeights(double resources, double population, double energy, double strategy) {
    public ImpactWeights {
        checkWeight(resources);
        checkWeight(population);
        checkWeight(energy);
        checkWeight(strategy);
    }

    public double valueOf(Impact impact) {
        double value = resources * impact.resources() + population * impact.population()
                + energy * impact.energy() + strategy * impact.strategy();
        if (!Double.isFinite(value)) {
            throw new ArithmeticException("Facility value is too large");
        }
        return value;
    }

    private static void checkWeight(double weight) {
        if (!Double.isFinite(weight) || weight < 0) {
            throw new IllegalArgumentException("Weights must be finite and nonnegative");
        }
    }
}
