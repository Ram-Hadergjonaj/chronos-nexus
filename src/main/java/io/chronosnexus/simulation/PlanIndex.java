package io.chronosnexus.simulation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.chronosnexus.scheduling.Schedule.Assignment;
import io.chronosnexus.scheduling.TravelLeg;

final class PlanIndex {
    private final Map<String, Set<Assignment>> byRoute = new HashMap<>();
    private final Map<String, List<Assignment>> byShip = new HashMap<>();
    private final Map<String, List<Assignment>> byResource = new HashMap<>();

    PlanIndex(List<Assignment> assignments) {
        for (Assignment assignment : assignments) {
            byShip.computeIfAbsent(assignment.spacecraftId(), id -> new ArrayList<>()).add(assignment);
            byResource.computeIfAbsent(assignment.mission().resource(), id -> new ArrayList<>()).add(assignment);
            for (TravelLeg leg : legs(assignment)) {
                byRoute.computeIfAbsent(leg.route().id(), id -> new LinkedHashSet<>()).add(assignment);
            }
        }
    }

    Set<Assignment> onRoute(String routeId) {
        return byRoute.getOrDefault(routeId, Set.of());
    }

    List<Assignment> onShip(String shipId) {
        return byShip.getOrDefault(shipId, List.of());
    }

    List<Assignment> forResource(String resource) {
        return byResource.getOrDefault(resource, List.of());
    }

    static List<TravelLeg> legs(Assignment assignment) {
        var legs = new ArrayList<>(assignment.repositioning());
        legs.addAll(assignment.delivery());
        return legs;
    }

    static double start(Assignment assignment) {
        return assignment.repositioning().isEmpty()
                ? assignment.departure() : assignment.repositioning().get(0).departure();
    }
}
