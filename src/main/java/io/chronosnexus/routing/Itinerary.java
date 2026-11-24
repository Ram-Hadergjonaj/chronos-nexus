package io.chronosnexus.routing;

import java.util.List;

import io.chronosnexus.graph.Route;

public record Itinerary(List<Route> routes, double cost) {
    public Itinerary {
        routes = List.copyOf(routes);
    }
}
