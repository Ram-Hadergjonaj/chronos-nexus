package io.chronosnexus.scheduling;

import io.chronosnexus.supply.SupplyMission;

import java.util.Set;

public record Mission(String id, String from, String to, String resource, double cargo,
        double deadline, int priority, int importance, double minimumReliability, Set<String> requiredCapabilities) {
    public Mission(String id, String from, String to, String resource, double cargo,
        double deadline, int priority, int importance, double minimumReliability) {
        this(id, from, to, resource, cargo, deadline, priority, importance, minimumReliability, Set.of());
    }

    public Mission {
        requiredCapabilities = Set.copyOf(requiredCapabilities);
        requiredCapabilities.forEach(Spacecraft::requireId);
        Spacecraft.requireId(id);
        Spacecraft.requireId(from);
        Spacecraft.requireId(to);
        Spacecraft.requireId(resource);
        Spacecraft.requireAmount(cargo);
        Spacecraft.requireAmount(deadline);
        Spacecraft.requireAmount(minimumReliability);
        if (minimumReliability > 1 || priority < 0 || importance < 0) {
            throw new IllegalArgumentException("Invalid mission requirements");
        }
    }

    public static Mission fromSupply(String id, SupplyMission supply, int priority,
            int importance, double minimumReliability) {
        return new Mission(id, supply.from(), supply.to(), supply.resource(), supply.amount(),
                supply.shortageDay() * 24, priority, importance, minimumReliability);
    }
}
