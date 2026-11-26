package io.chronosnexus.benchmark;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryType;
import java.util.Locale;

import io.chronosnexus.routing.CostProfile;
import io.chronosnexus.routing.RoutePlanner;
import io.chronosnexus.scheduling.MissionScheduler;
import io.chronosnexus.scheduling.Schedule.Assignment;
import io.chronosnexus.simulation.Simulation;
import io.chronosnexus.supply.SupplyPlanner;

public final class Benchmark {
    private Benchmark() {
    }

    public static void main(String[] args) {
        if (args.length < 2 || args.length > 3 || (args.length == 3 && !args[2].equals("reopen"))) {
            throw new IllegalArgumentException("Usage: Benchmark <small|medium|large|extreme> <local|full> [reopen]");
        }
        var size = BenchmarkData.Size.valueOf(args[0].toUpperCase(Locale.ROOT));
        var mode = Simulation.Replanning.valueOf(args[1].toUpperCase(Locale.ROOT));
        boolean reopening = args.length == 3;

        long start = System.nanoTime();
        var data = BenchmarkData.create(size, reopening);
        var routes = new RoutePlanner(data.graph());
        var simulation = new Simulation(data.graph(), new MissionScheduler(routes, 0),
                new SupplyPlanner(routes, CostProfile.FASTEST));
        var result = simulation.run(data.missions(), data.fleet(), data.events(), mode);
        long elapsed = System.nanoTime() - start;
        var change = result.changes().get(0);
        var search = routes.searchStats();
        long heapBytes = ManagementFactory.getMemoryPoolMXBeans().stream()
                .filter(pool -> pool.getType() == MemoryType.HEAP)
                .mapToLong(pool -> pool.getPeakUsage().getUsed())
                .sum();
        double totalArrival = result.schedule().assignments().stream().mapToDouble(Assignment::arrival).sum();
        double totalFuel = result.schedule().assignments().stream().mapToDouble(Assignment::fuelUsed).sum();

        System.out.println("size,mode,event,seed,planets,routes,missions,assigned,deferred,reconsidered,"
                + "arrival_hours,fuel,elapsed_ms,replan_ms,heap_pool_peaks_bytes,expanded,states,candidates,pruned");
        System.out.printf(Locale.ROOT, "%s,%s,%s,%d,%d,%d,%d,%d,%d,%d,%.0f,%.0f,%.3f,%.3f,%d,%d,%d,%d,%d%n",
                size, mode, reopening ? "reopen" : "close", BenchmarkData.SEED, size.planets, size.routes,
                size.missions, result.schedule().assignments().size(), result.schedule().deferred().size(),
                change.reconsidered().size(), totalArrival, totalFuel, elapsed / 1_000_000.0,
                change.replanningNanos() / 1_000_000.0, heapBytes, search.expanded(), search.states(),
                search.candidates(), search.pruned());
    }
}
