package io.chronosnexus.scheduling;

import io.chronosnexus.graph.Route;

public record TravelLeg(Route route, double departure, double arrival) {
}
