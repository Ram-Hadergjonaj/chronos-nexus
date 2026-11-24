package io.chronosnexus.routing;

import java.util.List;

import io.chronosnexus.graph.Route;

public record Itinerary(List<Route> routes, double cost) {
    public Itinerary {
        routes = List.copyOf(routes);
    }

    public double expectedTravelTime() {
        double time = 0;
        for (Route route : routes) {
            time += route.travelTime();
        }
        return time;
    }

    public double delayMargin() {
        double margin = 0;
        for (Route route : routes) {
            margin += route.delayMargin();
        }
        return margin;
    }

    public double fuelUsed() {
        double fuel = 0;
        for (Route route : routes) {
            fuel += route.fuelCost();
        }
        return fuel;
    }
}
