package io.chronosnexus.scenario;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

import io.chronosnexus.graph.Location;
import io.chronosnexus.scheduling.Schedule.Assignment;
import io.chronosnexus.supply.Stock;
import io.chronosnexus.supply.StockForecast;

record ResourceReport(double delivered, double waste, long shortages,
        double security, double survival, List<Shortage> predictions) {
    record Shortage(String location, String resource, double day) {
    }

    static ResourceReport project(Scenario scenario, List<Assignment> assignments, double end) {
        var stores = new LinkedHashMap<List<String>, Store>();
        var predictions = new ArrayList<Shortage>();
        for (Stock stock : scenario.stocks()) {
            stores.put(List.of(stock.location(), stock.resource()), new Store(stock));
            new StockForecast(stock, List.of()).shortageDay().ifPresent(day ->
                    predictions.add(new Shortage(stock.location(), stock.resource(), day)));
        }

        var changes = new ArrayList<Change>();
        for (var production : scenario.production()) {
            var store = stores.get(List.of(production.location(), production.resource()));
            changes.add(new Change(production.hour(), () -> {
                store.advance(production.hour());
                store.production = production.rate();
            }));
        }

        double[] delivered = {0};
        for (Assignment assignment : assignments) {
            var mission = assignment.mission();
            var source = stores.get(List.of(mission.from(), mission.resource()));
            var target = stores.get(List.of(mission.to(), mission.resource()));
            double[] cargo = {mission.cargo()};
            changes.add(new Change(assignment.departure(), () -> {
                if (source != null) {
                    source.advance(assignment.departure());
                    cargo[0] = Math.min(cargo[0], source.amount);
                    source.amount -= cargo[0];
                }
            }));
            changes.add(new Change(assignment.arrival(), () -> {
                double accepted = cargo[0];
                if (target != null) {
                    target.advance(assignment.arrival());
                    accepted = Math.min(accepted, target.stock.capacity() - target.amount);
                    target.amount += accepted;
                    target.waste += cargo[0] - accepted;
                }
                delivered[0] += accepted;
            }));
        }
        changes.sort(Comparator.comparingDouble(Change::hour));
        for (Change change : changes) {
            change.apply().run();
        }

        double waste = 0;
        long shortages = 0;
        double secure = 0;
        var adequacy = new LinkedHashMap<String, Double>();
        for (Store store : stores.values()) {
            store.advance(end);
            waste += store.waste;
            shortages += store.shortages;
            double ratio = store.adequacy();
            secure += ratio;
            adequacy.merge(store.stock.location(), ratio, Math::min);
        }

        double population = 0;
        double surviving = 0;
        for (Location location : scenario.locations()) {
            if (location.planetData() != null) {
                long size = location.planetData().population();
                population += size;
                surviving += size * adequacy.getOrDefault(location.id(), 1.0);
            }
        }
        return new ResourceReport(delivered[0], waste, shortages,
                stores.isEmpty() ? 1 : secure / stores.size(), population == 0 ? 1 : surviving / population,
                List.copyOf(predictions));
    }

    private record Change(double hour, Runnable apply) {
    }

    private static final class Store {
        final Stock stock;
        double amount;
        double production;
        double hour;
        double waste;
        long shortages;
        boolean belowReserve;

        Store(Stock stock) {
            this.stock = stock;
            amount = stock.amount();
            production = stock.production();
        }

        void advance(double until) {
            trackShortage();
            double balance = amount + (until - hour) / 24 * (production - stock.consumption());
            waste += Math.max(0, balance - stock.capacity());
            amount = Math.max(0, Math.min(stock.capacity(), balance));
            hour = until;
            trackShortage();
        }

        private void trackShortage() {
            boolean low = amount < stock.reserve()
                    || (amount == 0 && production < stock.consumption());
            if (low && !belowReserve) {
                shortages++;
            }
            belowReserve = low;
        }

        double adequacy() {
            double target = Math.max(stock.reserve(), stock.consumption() - production);
            return target == 0 ? 1 : Math.min(1, amount / target);
        }
    }
}
