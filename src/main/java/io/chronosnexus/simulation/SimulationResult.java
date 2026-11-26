package io.chronosnexus.simulation;

import java.util.List;

import io.chronosnexus.scheduling.Schedule;
import io.chronosnexus.supply.Stock;

public record SimulationResult(Schedule schedule, List<Change> changes, Cargo cargo) {
    public SimulationResult(Schedule schedule, List<Change> changes) {
        this(schedule, changes, null);
    }

    public SimulationResult {
        changes = List.copyOf(changes);
    }

    public record Cargo(int completed, double delivered, double waste, long shortages, List<Stock> stocks) {
        public Cargo {
            stocks = List.copyOf(stocks);
        }
    }

    public record Change(double hour, List<String> retained, List<String> reconsidered,
            List<String> interrupted, int assigned, long replanningNanos) {
        public Change {
            retained = List.copyOf(retained);
            reconsidered = List.copyOf(reconsidered);
            interrupted = List.copyOf(interrupted);
        }
    }
}
