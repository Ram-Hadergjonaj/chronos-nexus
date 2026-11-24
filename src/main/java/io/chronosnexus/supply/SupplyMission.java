package io.chronosnexus.supply;

import io.chronosnexus.routing.Itinerary;

public record SupplyMission(String from, String to, String resource, double amount,
        double arrivalDay, double shortageDay, Itinerary itinerary) {
}
