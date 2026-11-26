package io.chronosnexus.scheduling;

import io.chronosnexus.supply.SupplyMission;

public record Mission(String id, String from, String to, String resource, double cargo,
        double deadline, int priority, int importance, double minimumReliability) {
    public Mission {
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
