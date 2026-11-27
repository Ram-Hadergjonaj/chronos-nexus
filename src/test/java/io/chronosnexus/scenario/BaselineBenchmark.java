package io.chronosnexus.scenario;

import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.Locale;

import io.chronosnexus.simulation.Simulation.Replanning;

public final class BaselineBenchmark {
    private BaselineBenchmark() {}

    public static void main(String[] args) throws Exception {
        var reader = new ScenarioReader();
        var mode = Replanning.valueOf(args[2]);
        for (int i = 0; i < 3; i++) {
            ScenarioRun.execute(reader.read(Path.of(args[0])), mode);
        }
        System.gc();
        ManagementFactory.getMemoryPoolMXBeans().forEach(pool -> pool.resetPeakUsage());
        long start = System.nanoTime();
        var run = ScenarioRun.execute(reader.read(Path.of(args[1])), mode);
        double totalMs = (System.nanoTime() - start) / 1e6;
        var search = run.search();
        var changes = run.simulation().changes();
        double eventMs = changes.stream().mapToLong(c -> c.replanningNanos()).sum() / 1e6;
        var plans = run.simulation().schedule().assignments();
        long shipsUsed = plans.stream().map(plan -> plan.spacecraftId()).distinct().count();
        long detours = plans.stream().filter(plan -> plan.delivery().size() > 1).count();
        System.out.println("total_ms,simulation_ms,heap_pool_peaks_bytes,expanded,states,candidates,pruned,"
                + "score,completed,failed,delivered,shortages,waste,distance,fuel,transport,risk,events,event_ms,mean_replan_ms,ships_used,multi_leg_deliveries");
        System.out.printf(Locale.ROOT, "%.3f,%.3f,%d,%d,%d,%d,%d,%.6f,%d,%d,%.6f,%d,%.6f,%.6f,"
                        + "%.6f,%.6f,%.6f,%d,%.3f,%.3f,%d,%d%n",
                totalMs, run.nanos() / 1e6, run.heapPeak(), search.expanded(), search.states(), search.candidates(),
                search.pruned(), run.score(), run.simulation().cargo().completed(), ScenarioRun.failedMissions(run.simulation()),
                run.resources().delivered(), run.resources().shortages(), run.resources().waste(), run.distance(),
                run.fuel(), run.transport(), run.risk(), changes.size(), eventMs, changes.isEmpty() ? 0 : eventMs / changes.size(), shipsUsed, detours);
    }
}
