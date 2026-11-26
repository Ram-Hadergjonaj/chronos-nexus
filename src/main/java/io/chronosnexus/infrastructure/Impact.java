package io.chronosnexus.infrastructure;

public record Impact(double resources, double population, double energy, double strategy) {
    public Impact {
        if (!Double.isFinite(resources) || !Double.isFinite(population)
                || !Double.isFinite(energy) || !Double.isFinite(strategy)) {
            throw new IllegalArgumentException("Impacts must be finite");
        }
    }

    Impact plus(Impact other) {
        return new Impact(resources + other.resources, population + other.population,
                energy + other.energy, strategy + other.strategy);
    }
}
