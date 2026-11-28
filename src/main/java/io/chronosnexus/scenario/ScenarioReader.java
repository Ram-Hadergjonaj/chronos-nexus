package io.chronosnexus.scenario;

import java.io.IOException;
import java.io.LineNumberReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.graph.Location;
import io.chronosnexus.graph.Route;
import io.chronosnexus.infrastructure.Facility;
import io.chronosnexus.infrastructure.Impact;
import io.chronosnexus.infrastructure.ImpactWeights;
import io.chronosnexus.scenario.ScenarioRows.Row;
import io.chronosnexus.scheduling.Mission;
import io.chronosnexus.scheduling.Spacecraft;
import io.chronosnexus.supply.Stock;

import static io.chronosnexus.scenario.ScenarioRows.mission;
import static io.chronosnexus.scenario.ScenarioRows.requireLocation;

public final class ScenarioReader {
    public Scenario read(Path path) throws IOException {
        var locationRows = new ArrayList<Row>();
        var stocks = new ArrayList<Stock>();
        var stocksByLocation = new LinkedHashMap<String, List<Stock>>();
        var stockKeys = new HashSet<List<String>>();
        try (var reader = new LineNumberReader(Files.newBufferedReader(path))) {
            Row row;
            while ((row = ScenarioRows.next(reader, true)) != null) {
                if (row.type().equals("location")) {
                    locationRows.add(row);
                    continue;
                }
                try {
                    row.requireFields(7);
                    var stock = new Stock(row.text(1), row.text(2), row.number(3), row.number(4),
                            row.number(5), row.number(6), row.number(7));
                    if (!stockKeys.add(List.of(stock.location(), stock.resource()))) {
                        throw new IllegalArgumentException("Duplicate stock");
                    }
                    stocks.add(stock);
                    stocksByLocation.computeIfAbsent(stock.location(), id -> new ArrayList<>()).add(stock);
                } catch (RuntimeException e) {
                    throw row.error(e);
                }
            }
        }

        var graph = new GalaxyGraph();
        var locations = new ArrayList<Location>();
        for (Row row : locationRows) {
            try {
                var location = location(row, stocksByLocation.getOrDefault(row.text(1), List.of()));
                graph.addLocation(location);
                locations.add(location);
            } catch (RuntimeException e) {
                throw row.error(e);
            }
        }

        var routeNumbers = new RouteNumbers();
        var fleet = new ArrayList<Spacecraft>();
        var missions = new ArrayList<Mission>();
        var facilities = new ArrayList<Facility>();
        var eventRows = new ArrayList<Row>();
        var settings = new HashSet<String>();
        var importance = new LinkedHashMap<String, Integer>();
        int budget = 0;
        double supplyDays = 0;
        double delayFactor = 1;
        var impactWeights = new ImpactWeights(1, 1, 1, 1);
        var scoreWeights = Scenario.ScoreWeights.DEFAULT;
        try (var reader = new LineNumberReader(Files.newBufferedReader(path))) {
            Row row;
            while ((row = ScenarioRows.next(reader, false)) != null) {
                try {
                    switch (row.type()) {
                        case "resource" -> {
                            row.requireFields(2);
                            int weight = row.integer(2);
                            if (weight < 0 || importance.putIfAbsent(row.text(1), weight) != null) {
                                throw new IllegalArgumentException("Invalid or duplicate resource importance");
                            }
                        }
                        case "stock" -> requireLocation(graph, row.text(1));
                        case "route" -> graph.addRoute(route(row, routeNumbers));
                        case "ship" -> {
                            var capabilities = row.capabilitiesAfter(9);
                            requireLocation(graph, row.text(2));
                            fleet.add(new Spacecraft(row.text(1), row.text(2), row.number(3), row.number(4),
                                    row.number(5), row.number(6), row.number(7), row.number(8), row.number(9), capabilities));
                        }
                        case "mission" -> missions.add(mission(row, graph, 0));
                        case "facility" -> {
                            row.requireFields(9);
                            requireLocation(graph, row.text(2));
                            facilities.add(new Facility(row.text(1), row.text(2), Facility.Kind.valueOf(row.text(3)),
                                    row.integer(4), row.number(5), new Impact(row.number(6), row.number(7),
                                            row.number(8), row.number(9))));
                        }
                        case "route-status", "ship-loss", "urgent", "production" -> eventRows.add(row);
                        case "settings" -> {
                            uniqueSetting(settings, row, 3);
                            budget = row.integer(1);
                            supplyDays = row.number(2);
                            delayFactor = row.number(3);
                            if (budget < 0 || supplyDays < 0 || delayFactor < 0) {
                                throw new IllegalArgumentException("Settings must be nonnegative");
                            }
                        }
                        case "impact-weights" -> {
                            uniqueSetting(settings, row, 4);
                            impactWeights = new ImpactWeights(row.number(1), row.number(2), row.number(3), row.number(4));
                        }
                        case "score-weights" -> {
                            uniqueSetting(settings, row, 10);
                            scoreWeights = new Scenario.ScoreWeights(row.number(1), row.number(2), row.number(3),
                                    row.number(4), row.number(5), row.number(6), row.number(7), row.number(8),
                                    row.number(9), row.number(10));
                        }
                        default -> throw new IllegalArgumentException("Unknown record: " + row.type());
                    }
                } catch (RuntimeException e) {
                    throw row.error(e);
                }
            }
        }

        var events = ScenarioEvents.build(eventRows, graph, fleet, stocks, supplyDays, importance);
        return new Scenario(graph, List.copyOf(locations), List.copyOf(stocks), List.copyOf(fleet),
                List.copyOf(missions), List.copyOf(facilities), events,
                budget, impactWeights, scoreWeights, supplyDays, delayFactor, importance);
    }

    private static Location location(Row row, List<Stock> stocks) {
        var kind = Location.Kind.valueOf(row.text(2));
        row.requireFields(kind == Location.Kind.PLANET ? 9 : 5);
        Location.PlanetData data = null;
        if (kind == Location.Kind.PLANET) {
            var production = new LinkedHashMap<String, Double>();
            var consumption = new LinkedHashMap<String, Double>();
            var capacity = new LinkedHashMap<String, Double>();
            for (Stock stock : stocks) {
                production.put(stock.resource(), stock.production());
                consumption.put(stock.resource(), stock.consumption());
                capacity.put(stock.resource(), stock.capacity());
            }
            data = new Location.PlanetData(row.whole(6), production, consumption, capacity,
                    row.integer(7), row.integer(8), row.integer(9));
        }
        return new Location(row.text(1), kind, row.number(3), row.number(4), row.number(5), data);
    }

    private static Route route(Row row, RouteNumbers numbers) {
        row.requireFields(12);
        return new Route(row.text(1), row.text(2), row.text(3), Route.Kind.valueOf(row.text(4)),
                numbers.read(row, 5), numbers.read(row, 6), numbers.read(row, 7), numbers.read(row, 8),
                numbers.read(row, 9), numbers.read(row, 10), row.flag(11), numbers.read(row, 12));
    }

    private static final class RouteNumbers {
        private static final int SIZE = 256;
        private final String[] tokens = new String[SIZE];
        private final double[] values = new double[SIZE];

        double read(Row row, int field) {
            String token = row.text(field);
            int slot = token.hashCode() & (SIZE - 1);
            if (!token.equals(tokens[slot])) {
                values[slot] = row.number(field);
                tokens[slot] = token;
            }
            return values[slot];
        }
    }

    private static void uniqueSetting(HashSet<String> settings, Row row, int fields) {
        row.requireFields(fields);
        if (!settings.add(row.type())) {
            throw new IllegalArgumentException("Duplicate setting: " + row.type());
        }
    }
}
