package io.chronosnexus.infrastructure;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

public final class ConstructionPlanner {
    private final ImpactWeights weights;

    public ConstructionPlanner(ImpactWeights weights) {
        this.weights = Objects.requireNonNull(weights);
    }

    public ConstructionPlan plan(List<Facility> facilities, int budget) {
        if (budget < 0) {
            throw new IllegalArgumentException("Budget must be nonnegative");
        }

        var ids = new HashSet<String>();
        var candidates = new ArrayList<Facility>();
        long totalCost = 0;
        for (Facility facility : facilities) {
            if (!ids.add(facility.id())) {
                throw new IllegalArgumentException("Duplicate facility: " + facility.id());
            }
            if (facility.cost() <= budget && weights.valueOf(facility.impact()) > 0) {
                candidates.add(facility);
                totalCost += facility.cost();
            }
        }

        int limit = (int) Math.min(budget, totalCost);
        double[] best = new double[Math.addExact(limit, 1)];
        var taken = new ArrayList<BitSet>();
        for (Facility facility : candidates) {
            var choices = new BitSet();
            double value = weights.valueOf(facility.impact());
            // Descending budgets keep this facility from being used twice.
            for (int available = limit; available >= facility.cost(); available--) {
                double withFacility = best[available - facility.cost()] + value;
                if (!Double.isFinite(withFacility)) {
                    throw new ArithmeticException("Construction plan value is too large");
                }
                if (withFacility > best[available]) {
                    best[available] = withFacility;
                    choices.set(available);
                }
            }
            taken.add(choices);
        }

        int remaining = limit;
        var selected = new ArrayList<Facility>();
        for (int i = candidates.size() - 1; i >= 0; i--) {
            if (taken.get(i).get(remaining)) {
                Facility facility = candidates.get(i);
                selected.add(facility);
                remaining -= facility.cost();
            }
        }
        Collections.reverse(selected);
        return new ConstructionPlan(selected, limit - remaining, best[limit]);
    }
}
