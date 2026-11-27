package io.chronosnexus.scenario;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import io.chronosnexus.infrastructure.ConstructionPlan;
import java.util.LinkedHashMap;
import java.util.List;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.scenario.ScenarioRows.Row;
import io.chronosnexus.scheduling.Spacecraft;
import io.chronosnexus.simulation.GalaxyEvent;
import io.chronosnexus.supply.Stock;
import io.chronosnexus.supply.StockForecast;

final class ScenarioEvents {
    private ScenarioEvents() {
    }

    static List<GalaxyEvent> build(List<Row> rows, GalaxyGraph graph, List<Spacecraft> fleet,
            List<Stock> stocks, double supplyDays, java.util.Map<String, Integer> importance) {
        var events = new ArrayList<GalaxyEvent>();
        var resources = new LinkedHashMap<String, List<Stock>>();
        for (Stock stock : stocks) {
            resources.computeIfAbsent(stock.resource(), id -> new ArrayList<>()).add(stock);
        }
        if (supplyDays > 0) {
            var ordered = new ArrayList<>(resources.keySet());
            ordered.sort(Comparator.comparingInt((String resource) -> importance.getOrDefault(resource, 0)).reversed());
            for (String resource : ordered) {
                events.add(new GalaxyEvent.ProductionChange(0, resource, forecasts(resources.get(resource)), supplyDays, 0));
            }
        }

        var ships = new HashSet<String>();
        for (Spacecraft ship : fleet) {
            ships.add(ship.id());
        }
        var timed = new ArrayList<TimedRow>();
        for (Row row : rows) {
            try {
                double hour = row.number(1);
                if (hour < 0) {
                    throw new IllegalArgumentException("Event time must be nonnegative");
                }
                timed.add(new TimedRow(hour, row));
            } catch (RuntimeException e) {
                throw row.error(e);
            }
        }
        timed.sort(Comparator.comparingDouble(TimedRow::hour));
        for (TimedRow entry : timed) {
            Row row = entry.row();
            double hour = entry.hour();
            try {
                switch (row.type()) {
                    case "route-status" -> {
                        row.requireFields(3);
                        if (graph.findRoute(row.text(2)).isEmpty()) {
                            throw new IllegalArgumentException("Unknown route: " + row.text(2));
                        }
                        events.add(new GalaxyEvent.RouteStatus(hour, row.text(2), row.flag(3)));
                    }
                    case "ship-loss" -> {
                        row.requireFields(2);
                        if (!ships.remove(row.text(2))) {
                            throw new IllegalArgumentException("Unknown or lost ship: " + row.text(2));
                        }
                        events.add(new GalaxyEvent.ShipLoss(hour, row.text(2)));
                    }
                    case "urgent" -> events.add(new GalaxyEvent.UrgentMission(hour, ScenarioRows.mission(row, graph, 1)));
                    case "production" -> {
                        row.requireFields(5);
                        String location = row.text(2);
                        String resource = row.text(3);
                        double rate = row.number(4);
                        var inventory = resources.getOrDefault(resource, List.of());
                        Stock stock = inventory.stream().filter(item -> item.location().equals(location))
                                .findFirst().orElseThrow(() ->
                                        new IllegalArgumentException("Unknown stock: " + location + "/" + resource));
                        var changed = new Stock(location, resource, stock.amount(), rate, stock.consumption(),
                                stock.reserve(), stock.capacity());
                        events.add(new GalaxyEvent.ProductionChange(hour, resource, forecasts(List.of(changed)),
                                supplyDays, row.integer(5)));
                    }
                    default -> throw new IllegalArgumentException("Unknown event");
                }
            } catch (RuntimeException e) {
                throw row.error(e);
            }
        }
        return List.copyOf(events);
    }

    static List<GalaxyEvent> withConstruction(Scenario scenario, ConstructionPlan plan) {
        record Completion(double hour, String location, String resource, double delta) {}
        var completions = new ArrayList<Completion>();
        for (var facility : plan.facilities()) {
            var local = scenario.stocks().stream().filter(s -> s.location().equals(facility.location())).toList();
            var materials = local.stream().filter(s -> !s.resource().equalsIgnoreCase("energy")).toList();
            for (Stock stock : local) {
                double delta = stock.resource().equalsIgnoreCase("energy") ? facility.impact().energy()
                        : facility.impact().resources() / materials.size();
                if (delta != 0) {
                    completions.add(new Completion(facility.constructionHours(), stock.location(), stock.resource(), delta));
                }
            }
        }
        completions.sort(Comparator.comparingDouble(Completion::hour));
        var events = new ArrayList<>(scenario.events());
        events.sort(Comparator.comparingDouble(GalaxyEvent::hour));
        var rates = new HashMap<List<String>, Stock>();
        for (Stock stock : scenario.stocks()) {
            rates.put(List.of(stock.location(), stock.resource()), stock);
        }
        var result = new ArrayList<GalaxyEvent>();
        int eventIndex = 0;
        for (var completion : completions) {
            while (eventIndex < events.size() && events.get(eventIndex).hour() <= completion.hour()) {
                var event = events.get(eventIndex++);
                if (event instanceof GalaxyEvent.ProductionChange change) {
                    for (var forecast : change.forecasts()) {
                        Stock stock = forecast.stock();
                        rates.put(List.of(stock.location(), stock.resource()), stock);
                    }
                }
                result.add(event);
            }
            var key = List.of(completion.location(), completion.resource());
            Stock stock = rates.get(key);
            var updated = new Stock(stock.location(), stock.resource(), stock.amount(),
                    Math.max(0, stock.production() + completion.delta()), stock.consumption(),
                    stock.reserve(), stock.capacity());
            rates.put(key, updated);
            result.add(new GalaxyEvent.ProductionChange(completion.hour(), stock.resource(),
                    forecasts(List.of(updated)), scenario.supplyDays(), 0));
        }
        result.addAll(events.subList(eventIndex, events.size()));
        return result;
    }

    private static List<StockForecast> forecasts(List<Stock> stocks) {
        return stocks.stream().map(stock -> new StockForecast(stock, List.of())).toList();
    }

    private record TimedRow(double hour, Row row) {
    }
}
