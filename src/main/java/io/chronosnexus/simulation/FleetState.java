package io.chronosnexus.simulation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.chronosnexus.scheduling.Schedule.Assignment;
import io.chronosnexus.scheduling.Spacecraft;
import io.chronosnexus.scheduling.TravelLeg;

final class FleetState {
    private final Map<String, Spacecraft> ships = new LinkedHashMap<>();

    FleetState(List<Spacecraft> fleet) {
        for (Spacecraft ship : fleet) {
            if (ships.putIfAbsent(ship.id(), ship) != null) {
                throw new IllegalArgumentException("Duplicate spacecraft: " + ship.id());
            }
        }
    }

    void remove(String id) {
        if (ships.remove(id) == null) {
            throw new IllegalArgumentException("Unknown spacecraft: " + id);
        }
    }

    void complete(Assignment assignment) {
        Spacecraft ship = ships.get(assignment.spacecraftId());
        ships.put(ship.id(), move(ship, assignment.mission().to(), assignment.arrival(), assignment.fuelUsed()));
    }

    void interrupt(Assignment assignment, double hour) {
        Spacecraft ship = ships.get(assignment.spacecraftId());
        for (TravelLeg leg : PlanIndex.legs(assignment)) {
            if (leg.departure() >= hour) {
                break;
            }
            ship = move(ship, leg.route().toId(), leg.arrival(), leg.route().fuelCost());
        }
        ships.put(ship.id(), ship);
    }

    List<Spacecraft> availableAfter(List<Assignment> retained, double hour) {
        var projected = new LinkedHashMap<>(ships);
        for (Assignment assignment : retained) {
            Spacecraft ship = projected.get(assignment.spacecraftId());
            projected.put(ship.id(), move(ship, assignment.mission().to(), assignment.arrival(), assignment.fuelUsed()));
        }
        return projected.values().stream()
                .map(ship -> move(ship, ship.location(), Math.max(hour, ship.availableAt()), 0))
                .toList();
    }

    private static Spacecraft move(Spacecraft ship, String location, double hour, double fuelUsed) {
        return new Spacecraft(ship.id(), location, ship.cargoCapacity(), ship.fuelCapacity(),
                Math.max(0, ship.fuel() - fuelUsed), ship.speed(), hour, ship.reliability(), ship.operatingCost(), ship.capabilities());
    }
}
