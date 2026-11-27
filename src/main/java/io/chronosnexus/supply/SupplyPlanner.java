package io.chronosnexus.supply;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.chronosnexus.graph.Route;
import io.chronosnexus.routing.CostProfile;
import io.chronosnexus.routing.Itinerary;
import io.chronosnexus.routing.RoutePlanner;

public final class SupplyPlanner {
    private static final double HOURS_PER_DAY = 24;
    private final RoutePlanner routes;
    private final CostProfile profile;
    private final CostProfile quickest;
    private final Map<String, Integer> resourceImportance;

    public SupplyPlanner(RoutePlanner routes, CostProfile profile) {
        this(routes, profile, Map.of());
    }

    public SupplyPlanner(RoutePlanner routes, CostProfile profile, Map<String, Integer> resourceImportance) {
        this.resourceImportance = Map.copyOf(resourceImportance);
        this.routes = Objects.requireNonNull(routes);
        this.profile = Objects.requireNonNull(profile);
        this.quickest = new CostProfile(0, 1, 0, 0, 0, profile.delayFactor(),
                new CostProfile.Scales(1, 1, 1));
    }

    public int importance(String resource) {
        return resourceImportance.getOrDefault(resource, 0);
    }

    public List<SupplyMission> plan(List<StockForecast> forecasts, double horizonDays) {
        Stock.checkAmount(horizonDays);
        Map<StockKey, StockForecast> inventory = new LinkedHashMap<>();
        for (StockForecast forecast : forecasts) {
            var key = new StockKey(forecast.stock().location(), forecast.stock().resource());
            if (inventory.putIfAbsent(key, forecast) != null) {
                throw new IllegalArgumentException("Duplicate stock: " + key);
            }
        }

        var targets = new ArrayList<>(inventory.keySet());
        targets.sort(Comparator.comparingInt((StockKey key) -> importance(key.resource())).reversed()
                .thenComparingDouble(key -> shortage(inventory.get(key))));
        var missions = new ArrayList<SupplyMission>();
        for (StockKey target : targets) {
            var usedSources = new HashSet<StockKey>();
            var receiver = inventory.get(target);
            while (shortage(receiver) < horizonDays) {
                SupplyMission best = null;
                for (var entry : inventory.entrySet()) {
                    StockKey source = entry.getKey();
                    if (source.equals(target) || !source.resource().equals(target.resource())
                            || usedSources.contains(source)) {
                        continue;
                    }
                    var offer = offer(entry.getValue(), receiver, horizonDays);
                    if (offer != null && (best == null || compare(offer, best) < 0)) {
                        best = offer;
                    }
                }
                if (best == null) {
                    break;
                }
                var source = new StockKey(best.from(), best.resource());
                usedSources.add(source);
                inventory.put(source, inventory.get(source).dispatch(best.amount()));
                receiver = receiver.reserve(new ReservedDelivery(best.arrivalDay(), best.amount()));
                inventory.put(target, receiver);
                missions.add(best);
            }
        }
        return List.copyOf(missions);
    }

    private SupplyMission offer(StockForecast source, StockForecast receiver, double horizon) {
        var donor = source.stock();
        double spare = source.spareThrough(horizon);
        if (spare <= 0) {
            return null;
        }
        String from = donor.location();
        String to = receiver.stock().location();
        var cheapest = routes.findRoute(from, to, profile, Double.POSITIVE_INFINITY);
        if (cheapest.isEmpty()) {
            return null;
        }
        var best = shipment(cheapest.orElseThrow(), donor, receiver, horizon, spare);
        var fastest = routes.findRoute(from, to, quickest, Double.POSITIVE_INFINITY).orElseThrow();
        var quick = shipment(fastest, donor, receiver, horizon, spare);
        return quick != null && (best == null || compare(quick, best) < 0) ? quick : best;
    }

    private SupplyMission shipment(Itinerary itinerary, Stock donor, StockForecast receiver,
            double horizon, double spare) {
        double arrival = (itinerary.expectedTravelTime() + profile.delayFactor() * itinerary.delayMargin())
                / HOURS_PER_DAY;
        double deadline = shortage(receiver);
        if (arrival > deadline) {
            return null;
        }

        double amount = Math.min(spare, receiver.shipmentLimit(arrival, horizon));
        double cost = 0;
        for (Route route : itinerary.routes()) {
            amount = Math.min(amount, route.capacity());
            cost += profile.cost(route);
        }
        if (amount <= 0) {
            return null;
        }
        return new SupplyMission(donor.location(), receiver.stock().location(), donor.resource(),
                amount, arrival, deadline, new Itinerary(itinerary.routes(), cost));
    }

    private static double shortage(StockForecast forecast) {
        return forecast.shortageDay().orElse(Double.POSITIVE_INFINITY);
    }

    private static int compare(SupplyMission first, SupplyMission second) {
        int cost = Double.compare(first.itinerary().cost() / first.amount(),
                second.itinerary().cost() / second.amount());
        return cost != 0 ? cost : Double.compare(first.arrivalDay(), second.arrivalDay());
    }

    private record StockKey(String location, String resource) {
    }
}
