package io.chronosnexus.simulation;

import java.util.List;

import io.chronosnexus.scheduling.Schedule;

public record SimulationResult(Schedule schedule, List<Change> changes) {
    public SimulationResult {
        changes = List.copyOf(changes);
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
