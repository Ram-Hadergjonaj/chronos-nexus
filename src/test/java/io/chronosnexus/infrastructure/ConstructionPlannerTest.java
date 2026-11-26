package io.chronosnexus.infrastructure;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConstructionPlannerTest {
    private final ConstructionPlanner planner = new ConstructionPlanner(new ImpactWeights(1, 2, 3, 4));

    @Test
    void findsTheBestCombinationAndAppliesEffectsWhenConstructionFinishes() {
        var farm = facility("farm", "A", Facility.Kind.FARM, 3, 4, new Impact(4, 0, 0, 0));
        var hospital = facility("hospital", "A", Facility.Kind.HOSPITAL, 5, 8, new Impact(0, 4, 0, 0));
        var factory = facility("factory", "B", Facility.Kind.FACTORY, 6, 2, new Impact(10, 0, 0, 0));

        var plan = planner.plan(List.of(farm, hospital, factory), 8);

        assertEquals(List.of(farm, hospital), plan.facilities());
        assertEquals(8, plan.totalCost());
        assertEquals(12, plan.totalValue());
        assertEquals(new Impact(0, 0, 0, 0), plan.impactAt("A", 3));
        assertEquals(farm.impact(), plan.impactAt("A", 4));
        assertEquals(new Impact(4, 4, 0, 0), plan.impactAt("A", 8));
        assertEquals(new Impact(0, 0, 0, 0), plan.impactAt("B", 10));
    }

    @Test
    void matchesExhaustiveSearchOnSmallSeededCases() {
        var random = new Random(17);
        var weights = new ImpactWeights(1, 2, 3, 4);
        for (int trial = 0; trial < 30; trial++) {
            var facilities = new ArrayList<Facility>();
            for (int i = 0; i < 7; i++) {
                facilities.add(facility("farm" + i, "A", Facility.Kind.FARM, random.nextInt(10), i,
                        new Impact(random.nextInt(15) - 7, random.nextInt(5), 0, random.nextInt(3))));
            }
            int budget = random.nextInt(22);
            var plan = planner.plan(facilities, budget);

            assertEquals(exhaustiveValue(facilities, weights, budget), plan.totalValue());
            assertEquals(plan.totalValue(), plan.facilities().stream()
                    .mapToDouble(facility -> weights.valueOf(facility.impact())).sum());
            assertEquals(plan.totalCost(), plan.facilities().stream().mapToInt(Facility::cost).sum());
            assertTrue(plan.totalCost() <= budget);
        }
    }

    @Test
    void includesUsefulFreeFacilitiesOnceAndRejectsDuplicateIds() {
        var farm = facility("farm", "A", Facility.Kind.FARM, 0, 0, new Impact(3, 0, 0, 0));
        var mine = facility("mine", "A", Facility.Kind.MINE, 0, 0, new Impact(-1, 0, 0, 0));
        var plan = planner.plan(List.of(farm, mine), 0);

        assertEquals(List.of(farm), plan.facilities());
        assertEquals(3, plan.totalValue());
        assertEquals(farm.impact(), plan.impactAt("A", 0));
        assertThrows(IllegalArgumentException.class, () -> planner.plan(List.of(farm, farm), 0));
    }

    private static double exhaustiveValue(List<Facility> facilities, ImpactWeights weights, int budget) {
        double best = 0;
        for (int mask = 0; mask < (1 << facilities.size()); mask++) {
            int cost = 0;
            double value = 0;
            for (int i = 0; i < facilities.size(); i++) {
                if ((mask & (1 << i)) != 0) {
                    Facility facility = facilities.get(i);
                    cost += facility.cost();
                    value += weights.valueOf(facility.impact());
                }
            }
            if (cost <= budget) {
                best = Math.max(best, value);
            }
        }
        return best;
    }

    private static Facility facility(String id, String location, Facility.Kind kind, int cost,
            double hours, Impact impact) {
        return new Facility(id, location, kind, cost, hours, impact);
    }
}
