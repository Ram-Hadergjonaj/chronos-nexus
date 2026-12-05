package io.chronosnexus.scenario;

import java.nio.file.Path;
import java.util.List;
import java.util.TreeMap;
import java.util.Comparator;
import io.chronosnexus.infrastructure.ConstructionPlan;
import io.chronosnexus.simulation.ExactMissionSearch;
import io.chronosnexus.simulation.ExactMissionSearch.Mode;

public final class SchedulingExperiment {
    public static void main(String[] args) throws Exception {
        var scenario = new ScenarioReader().read(Path.of(args[0]));
        var mode = Mode.valueOf(args[1]);
        for (int i = 0; i < 3; i++) ExactMissionSearch.solve(scenario, mode);
        long start = System.nanoTime();
        var result = ExactMissionSearch.solve(scenario, mode);
        var run = ScenarioRun.evaluate(scenario, new ConstructionPlan(List.of(), 0, 0),
                result.replay(), result.routing(), result.horizon(), start);
        var plans = result.replay().schedule();
        var completed = new TreeMap<Integer, Integer>(Comparator.reverseOrder());
        var deferred = new TreeMap<Integer, Integer>(Comparator.reverseOrder());
        for (var mission : scenario.missions()) {
            completed.merge(mission.priority(), result.completed().contains(mission.id()) ? 1 : 0, Integer::sum);
            deferred.putIfAbsent(mission.priority(), 0);
        }
        for (var d : plans.deferred()) deferred.merge(d.mission().priority(), 1, Integer::sum);
        double penalty = scenario.scoreWeights().search() * result.routing().states();
        System.out.println("completed=" + completed);
        System.out.println("deferred=" + deferred);
        System.out.println("plan=" + plans);
        System.out.println("weights=" + scenario.scoreWeights());
        System.out.println("horizon=" + result.horizon());
        System.out.println("proven=" + result.proven());
        System.out.println("visited=" + result.visited());
        System.out.println("pruned=" + result.pruned());
        System.out.println("pairs=" + result.pairs());
        System.out.println("rejected=" + result.rejected());
        System.out.println("routing=" + result.routing().states());
        System.out.println("routingStats=" + result.routing());
        System.out.println("replayRouting=" + result.replayRoutingStates());
        System.out.println("cargo=" + run.resources().delivered());
        System.out.println("shortages=" + run.resources().shortages());
        System.out.println("waste=" + run.resources().waste());
        System.out.println("transport=" + run.transport());
        System.out.println("fuel=" + run.fuel());
        System.out.println("risk=" + run.risk());
        System.out.println("before=" + (run.score() + penalty));
        System.out.println("penalty=" + penalty);
        System.out.println("after=" + run.score());
        System.out.println("solverNanos=" + result.solverNanos());
        System.out.println("totalNanos=" + run.nanos());
    }
}
