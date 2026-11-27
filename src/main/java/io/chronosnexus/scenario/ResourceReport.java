package io.chronosnexus.scenario;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import io.chronosnexus.graph.Location;
import io.chronosnexus.infrastructure.ConstructionPlan;
import io.chronosnexus.simulation.SimulationResult.Cargo;
import io.chronosnexus.supply.Stock;
import io.chronosnexus.supply.StockForecast;

record ResourceReport(double delivered, double waste, long shortages,
        double security, double survival, List<Shortage> predictions) {
    record Shortage(String location, String resource, double day) {
    }

    static ResourceReport from(Scenario scenario, Cargo cargo, ConstructionPlan construction) {
        var predictions = new ArrayList<Shortage>();
        for (Stock stock : scenario.stocks()) {
            new StockForecast(stock, List.of()).shortageDay().ifPresent(day ->
                    predictions.add(new Shortage(stock.location(), stock.resource(), day)));
        }

        double secure = 0;
        var adequacy = new HashMap<String, Double>();
        for (Stock stock : cargo.stocks()) {
            double target = Math.max(stock.reserve(), -stock.dailyChange());
            double ratio = target == 0 ? 1 : Math.min(1, stock.amount() / target);
            secure += ratio;
            adequacy.merge(stock.location(), ratio, Math::min);
        }

        var populationChange = new HashMap<String, Double>();
        for (var facility : construction.facilities()) {
            populationChange.merge(facility.location(), facility.impact().population(), Double::sum);
        }
        double population = 0;
        double surviving = 0;
        for (Location location : scenario.locations()) {
            if (location.planetData() != null) {
                double size = Math.max(0, location.planetData().population() + populationChange.getOrDefault(location.id(), 0.0));
                population += size;
                surviving += size * adequacy.getOrDefault(location.id(), 1.0);
            }
        }
        return new ResourceReport(cargo.delivered(), cargo.waste(), cargo.shortages(),
                cargo.stocks().isEmpty() ? 1 : secure / cargo.stocks().size(),
                population == 0 ? 1 : surviving / population, List.copyOf(predictions));
    }
}
