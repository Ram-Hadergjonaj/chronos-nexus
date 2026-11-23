package io.chronosnexus.graph;

import java.util.Map;
import java.util.Objects;

public record Location(String id, Kind kind, double x, double y, double z, PlanetData planetData) {
    public enum Kind { PLANET, COLONY, STATION }

    public Location {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Location ID must not be blank");
        }
        Objects.requireNonNull(kind, "kind");
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("Coordinates must be finite");
        }
        if (kind == Kind.PLANET) {
            Objects.requireNonNull(planetData, "planetData");
        }
    }

    public record PlanetData(
            long population,
            Map<String, Double> production,
            Map<String, Double> consumption,
            Map<String, Double> storageCapacity,
            int technologyLevel,
            int defenseLevel,
            int strategicImportance) {
        public PlanetData {
            if (population < 0 || technologyLevel < 0 || defenseLevel < 0 || strategicImportance < 0) {
                throw new IllegalArgumentException("Planet attributes must be nonnegative");
            }
            production = copyResourceAmounts(production);
            consumption = copyResourceAmounts(consumption);
            storageCapacity = copyResourceAmounts(storageCapacity);
        }

        private static Map<String, Double> copyResourceAmounts(Map<String, Double> amounts) {
            var copy = Map.copyOf(amounts);
            copy.forEach((resource, amount) -> {
                if (resource.isBlank() || !Double.isFinite(amount) || amount < 0) {
                    throw new IllegalArgumentException("Invalid resource amount for " + resource);
                }
            });
            return copy;
        }
    }
}
