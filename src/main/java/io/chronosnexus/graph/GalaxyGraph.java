package io.chronosnexus.graph;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class GalaxyGraph {
    private final Map<String, Location> locations = new HashMap<>();
    private final Map<String, List<String>> outgoingRouteIds = new HashMap<>();
    private final Map<String, List<Route>> outgoingSnapshots = new ConcurrentHashMap<>();
    private final Map<String, Route> routes = new HashMap<>();

    private double minimumTravelTime = Double.POSITIVE_INFINITY;

    public double minimumTravelTime() {
        return minimumTravelTime;
    }

    public void addLocation(Location location) {
        if (locations.putIfAbsent(location.id(), location) != null) {
            throw new IllegalArgumentException("Duplicate location ID: " + location.id());
        }
        outgoingRouteIds.put(location.id(), new ArrayList<>());
    }

    public void addRoute(Route route) {
        var outgoing = outgoingRouteIds.get(route.fromId());
        if (outgoing == null || !locations.containsKey(route.toId())) {
            throw new IllegalArgumentException("Both route endpoints must exist");
        }
        if (routes.putIfAbsent(route.id(), route) != null) {
            throw new IllegalArgumentException("Duplicate route ID: " + route.id());
        }
        outgoing.add(route.id());
        outgoingSnapshots.remove(route.fromId());
        minimumTravelTime = Math.min(minimumTravelTime, route.travelTime());
    }

    public Optional<Location> findLocation(String locationId) {
        return Optional.ofNullable(locations.get(locationId));
    }

    public Optional<Route> findRoute(String routeId) {
        return Optional.ofNullable(routes.get(routeId));
    }

    public List<Route> outgoingRoutes(String locationId) {
        if (locationId != null) {
            var snapshot = outgoingSnapshots.get(locationId);
            if (snapshot != null) {
                return snapshot;
            }
        }
        var outgoing = outgoingRouteIds.get(locationId);
        if (outgoing == null) {
            throw new NoSuchElementException("Unknown location: " + locationId);
        }
        return outgoingSnapshots.computeIfAbsent(locationId, id -> outgoing.stream().map(routes::get).toList());
    }

    public void setRouteAvailable(String routeId, boolean available) {
        var route = routes.get(routeId);
        if (route == null) {
            throw new NoSuchElementException("Unknown route: " + routeId);
        }
        routes.put(routeId, route.withAvailability(available));
        outgoingSnapshots.remove(route.fromId());
    }
}
