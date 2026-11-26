package io.chronosnexus.scenario;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.scenario.ScenarioRows.Row;
import io.chronosnexus.scheduling.Spacecraft;
import io.chronosnexus.simulation.GalaxyEvent;
import io.chronosnexus.supply.Stock;
import io.chronosnexus.supply.StockForecast;

record ScenarioEvents(List<GalaxyEvent> events, List<Scenario.Production> production) {
    static ScenarioEvents build(List<Row> rows, GalaxyGraph graph, List<Spacecraft> fleet,
            List<Stock> stocks, double supplyDays) {
        var events = new ArrayList<GalaxyEvent>();
        var production = new ArrayList<Scenario.Production>();
        var resources = new LinkedHashMap<String, List<Stock>>();
        for (Stock stock : stocks) {
            resources.computeIfAbsent(stock.resource(), id -> new ArrayList<>()).add(stock);
        }
        if (supplyDays > 0) {
            resources.forEach((resource, inventory) -> events.add(
                    new GalaxyEvent.ProductionChange(0, resource, forecasts(inventory), supplyDays, 0)));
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
        var previousChange = new LinkedHashMap<String, Double>();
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
                        double days = (hour - previousChange.getOrDefault(resource, 0.0)) / 24;
                        boolean found = false;
                        for (int i = 0; i < inventory.size(); i++) {
                            Stock stock = inventory.get(i);
                            boolean changed = stock.location().equals(location);
                            found |= changed;
                            double amount = new StockForecast(stock, List.of()).amountAt(days);
                            inventory.set(i, new Stock(stock.location(), resource, amount,
                                    changed ? rate : stock.production(), stock.consumption(),
                                    stock.reserve(), stock.capacity()));
                        }
                        if (!found) {
                            throw new IllegalArgumentException("Unknown stock: " + location + "/" + resource);
                        }
                        previousChange.put(resource, hour);
                        production.add(new Scenario.Production(hour, location, resource, rate));
                        events.add(new GalaxyEvent.ProductionChange(hour, resource, forecasts(inventory),
                                supplyDays, row.integer(5)));
                    }
                    default -> throw new IllegalArgumentException("Unknown event");
                }
            } catch (RuntimeException e) {
                throw row.error(e);
            }
        }
        return new ScenarioEvents(List.copyOf(events), List.copyOf(production));
    }

    private static List<StockForecast> forecasts(List<Stock> stocks) {
        return stocks.stream().map(stock -> new StockForecast(stock, List.of())).toList();
    }

    private record TimedRow(double hour, Row row) {
    }
}
