package io.chronosnexus.infrastructure;

import java.util.List;

public record ConstructionPlan(List<Facility> facilities, int totalCost, double totalValue) {
    public ConstructionPlan {
        facilities = List.copyOf(facilities);
    }

    public Impact impactAt(String location, double elapsedHours) {
        if (!Double.isFinite(elapsedHours) || elapsedHours < 0) {
            throw new IllegalArgumentException("Elapsed hours must be finite and nonnegative");
        }
        var impact = new Impact(0, 0, 0, 0);
        for (Facility facility : facilities) {
            if (facility.location().equals(location) && facility.constructionHours() <= elapsedHours) {
                impact = impact.plus(facility.impact());
            }
        }
        return impact;
    }
}
