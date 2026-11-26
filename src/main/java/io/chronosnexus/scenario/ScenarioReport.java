package io.chronosnexus.scenario;

import java.io.PrintStream;
import java.util.Locale;

import io.chronosnexus.scheduling.TravelLeg;
import io.chronosnexus.simulation.Simulation.Replanning;

public final class ScenarioReport {
    private ScenarioReport() {
    }

    public static void write(Scenario scenario, Replanning mode, PrintStream out) {
        var run = ScenarioRun.execute(scenario, mode);
        var schedule = run.simulation().schedule();

        out.println("Civilization plan");
        out.printf(Locale.ROOT, "mode=%s horizon-hours=%.2f locations=%d stocks=%d ships=%d%n",
                mode, run.horizon(), scenario.locations().size(), scenario.stocks().size(), scenario.fleet().size());
        out.println("Spacecraft assignments");
        for (var assignment : schedule.assignments()) {
            out.println(assignment.mission().id() + " -> " + assignment.spacecraftId());
        }
        out.println("Resource allocation plan");
        for (var assignment : schedule.assignments()) {
            var mission = assignment.mission();
            out.printf(Locale.ROOT, "%s %s -> %s %.2f %s%n",
                    mission.id(), mission.from(), mission.to(), mission.cargo(), mission.resource());
        }
        out.println("Mission schedule (hours)");
        for (var assignment : schedule.assignments()) {
            out.printf(Locale.ROOT, "%s departure=%.2f arrival=%.2f deadline=%.2f%n", assignment.mission().id(),
                    assignment.departure(), assignment.arrival(), assignment.mission().deadline());
        }
        for (var item : schedule.deferred()) {
            out.println(item.mission().id() + " deferred: " + item.reason());
        }
        out.println("Route selections");
        for (var assignment : schedule.assignments()) {
            out.println(assignment.mission().id() + " reposition=" + assignment.repositioning().stream()
                    .map(ScenarioReport::leg).toList() + " delivery="
                    + assignment.delivery().stream().map(ScenarioReport::leg).toList());
        }
        out.println("Infrastructure construction decisions");
        out.printf(Locale.ROOT, "spent=%d budget=%d value=%.2f%n",
                run.construction().totalCost(), scenario.budget(), run.construction().totalValue());
        for (var facility : run.construction().facilities()) {
            out.printf(Locale.ROOT, "%s %s at %s complete-hour=%.2f %s%n",
                    facility.id(), facility.kind(), facility.location(), facility.constructionHours(), facility.impact());
        }
        out.println("Predicted future shortages (initial projection, days)");
        for (var prediction : run.resources().predictions()) {
            out.printf(Locale.ROOT, "%s %s shortage-day=%.2f%n",
                    prediction.location(), prediction.resource(), prediction.day());
        }
        out.println("Dynamic replanning decisions");
        for (var change : run.simulation().changes()) {
            out.printf(Locale.ROOT, "hour=%.2f retained=%s reconsidered=%s interrupted=%s assigned=%d%n",
                    change.hour(), change.retained(), change.reconsidered(), change.interrupted(), change.assigned());
        }
        out.println("Civilization score");
        out.printf(Locale.ROOT, "score=%.4f weights=%s%n", run.score(), scenario.scoreWeights());
        writeStatistics(run, out);
    }

    private static void writeStatistics(ScenarioRun run, PrintStream out) {
        var schedule = run.simulation().schedule();
        var search = run.search();
        double pruned = search.candidates() == 0 ? 0 : 100.0 * search.pruned() / search.candidates();
        double replanMs = run.simulation().changes().stream().mapToLong(change -> change.replanningNanos())
                .average().orElse(0) / 1_000_000;
        out.println("Performance statistics (projected outcomes)");
        out.printf(Locale.ROOT, "survival-estimate=%.4f resource-security=%.4f resources-delivered=%.2f "
                        + "resource-shortages=%d resource-waste=%.2f%n",
                run.resources().survival(), run.resources().security(), run.resources().delivered(),
                run.resources().shortages(), run.resources().waste());
        out.printf(Locale.ROOT, "completed-missions=%d failed-missions=%d distance=%.2f fuel=%.2f "
                        + "transport-cost=%.2f total-risk=%.2f%n",
                schedule.assignments().size(), schedule.deferred().size(),
                run.distance(), run.fuel(), run.transport(), run.risk());
        out.printf(Locale.ROOT, "graph-node-expansions=%d candidates-evaluated=%d states-explored=%d "
                        + "search-space-reduction=%.2f%%%n",
                search.expanded(), search.candidates(), search.states(), pruned);
        out.printf(Locale.ROOT, "dynamic-events=%d average-replanning-ms=%.3f execution-ms=%.3f "
                        + "jvm-heap-pool-peaks-bytes=%d%n", run.simulation().changes().size(), replanMs,
                run.nanos() / 1_000_000.0, run.heapPeak());
    }

    private static String leg(TravelLeg leg) {
        return String.format(Locale.ROOT, "%s@%.2f-%.2f", leg.route().id(), leg.departure(), leg.arrival());
    }
}
