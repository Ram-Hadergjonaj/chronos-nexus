package io.chronosnexus.simulation;

import static io.chronosnexus.simulation.ExactMissionSearch.Mode.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import io.chronosnexus.routing.RoutePlanner;
import io.chronosnexus.scenario.Scenario;
import io.chronosnexus.scenario.ScenarioReader;
import io.chronosnexus.scheduling.Schedule.Assignment;

class ExactMissionSearchTest {
    private Scenario read(String name) throws Exception {
        return new ScenarioReader().read(Path.of("src/test/resources/attempt18", name + ".scenario"));
    }

    @Test void findsBothDeliveriesWithoutPinning() throws Exception {
        var s = read("witness");
        var greedy = ExactMissionSearch.solve(s, GREEDY);
        assertEquals(Set.of("first"), greedy.completed());
        for (var mode : List.of(EXHAUSTIVE, BOUND)) {
            var result = ExactMissionSearch.solve(s, mode);
            assertTrue(result.proven());
            assertEquals(Set.of("first", "second"), result.completed());
            assertEquals(12, result.replay().cargo().delivered());
            var plans = result.replay().schedule().assignments();
            assertEquals(List.of("B", "A"), plans.stream().map(Assignment::spacecraftId).toList());
            assertEquals(List.of(5.0, 3.0), plans.stream().map(Assignment::arrival).toList());
            var reverse = new ArrayList<>(s.missions());
            Collections.reverse(reverse);
            assertEquals(result.completed(), new ExactMissionSearch(s, mode, 100).run(reverse).completed());
        }
    }

    @Test void rejectsJointReservationsAndKeepsHigherPriority() throws Exception {
        for (String name : List.of("stock", "route")) {
            var s = read(name);
            var full = ExactMissionSearch.solve(s, EXHAUSTIVE);
            var bound = ExactMissionSearch.solve(s, BOUND);
            assertTrue(full.proven() && bound.proven());
            assertEquals(Set.of("first"), full.completed());
            assertEquals(full.completed(), bound.completed());
            assertEquals(full.visited(), bound.visited());
            assertEquals(0, bound.pruned());
            assertEquals(4, bound.replay().cargo().delivered());
            for (var m : s.missions()) {
                var solo = new Scenario(s.graph(), s.locations(), s.stocks(), s.fleet(), List.of(m),
                        s.facilities(), s.events(), s.budget(), s.impactWeights(), s.scoreWeights(),
                        s.supplyDays(), s.delayFactor());
                assertEquals(Set.of(m.id()), ExactMissionSearch.solve(solo, GREEDY).completed());
            }
        }
    }

    @Test void distinguishesCutoffFromProofAtBudgetBoundary() throws Exception {
        var s = read("witness");
        var cutoff = new ExactMissionSearch(s, BOUND, 1).run();
        assertFalse(cutoff.proven());
        assertEquals(1, cutoff.visited());
        assertEquals(Set.of("first"), cutoff.completed());
        var full = ExactMissionSearch.solve(s, EXHAUSTIVE);
        assertTrue(new ExactMissionSearch(s, EXHAUSTIVE, full.visited()).run().proven());
        var seed = new ExactMissionSearch(read("single"), BOUND, 1).run();
        assertTrue(seed.proven());
        assertEquals(1, seed.pruned());
    }

    @Test void replayRejectsChangedTime() throws Exception {
        var s = read("single");
        var plan = ExactMissionSearch.solve(s, GREEDY).replay().schedule().assignments().get(0);
        var changed = new Assignment(plan.mission(), plan.spacecraftId(), plan.departure(),
                plan.arrival() + 1, plan.fuelUsed(), plan.repositioning(), plan.delivery());
        var search = new ExactMissionSearch(s, BOUND, 1);
        assertThrows(IllegalStateException.class, () -> search.replay(List.of(changed),
                new RoutePlanner(s.graph()), new HashSet<>()));
    }
}
