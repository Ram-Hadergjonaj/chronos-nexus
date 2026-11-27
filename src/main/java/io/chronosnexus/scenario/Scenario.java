package io.chronosnexus.scenario;

import java.util.List;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.graph.Location;
import io.chronosnexus.infrastructure.Facility;
import io.chronosnexus.infrastructure.ImpactWeights;
import io.chronosnexus.scheduling.Mission;
import io.chronosnexus.scheduling.Spacecraft;
import io.chronosnexus.simulation.GalaxyEvent;
import io.chronosnexus.supply.Stock;

public record Scenario(GalaxyGraph graph, List<Location> locations, List<Stock> stocks,
        List<Spacecraft> fleet, List<Mission> missions, List<Facility> facilities,
        List<GalaxyEvent> events, int budget, ImpactWeights impactWeights,
        ScoreWeights scoreWeights, double supplyDays, double delayFactor, java.util.Map<String, Integer> resourceImportance) {
    public Scenario {
        resourceImportance = java.util.Map.copyOf(resourceImportance);
    }

    public Scenario(GalaxyGraph graph, List<Location> locations, List<Stock> stocks,
        List<Spacecraft> fleet, List<Mission> missions, List<Facility> facilities,
        List<GalaxyEvent> events, int budget, ImpactWeights impactWeights,
        ScoreWeights scoreWeights, double supplyDays, double delayFactor) {
        this(graph, locations, stocks, fleet, missions, facilities, events, budget, impactWeights,
                scoreWeights, supplyDays, delayFactor, java.util.Map.of());
    }

    public record ScoreWeights(double survival, double security, double development, double missions,
            double transport, double waste, double failures, double risk, double energy, double search) {
        public static final ScoreWeights DEFAULT = new ScoreWeights(100, 30, 1, 10, 1, 1, 10, 5, 1, 0.001);

        public ScoreWeights {
            for (double weight : new double[] {survival, security, development, missions, transport,
                    waste, failures, risk, energy, search}) {
                if (!Double.isFinite(weight) || weight < 0) {
                    throw new IllegalArgumentException("Score weights must be finite and nonnegative");
                }
            }
        }
    }
}
