package io.chronosnexus.simulation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.chronosnexus.scheduling.Mission;
import io.chronosnexus.scheduling.Schedule;
import io.chronosnexus.scheduling.Schedule.Assignment;
import io.chronosnexus.scheduling.Schedule.Deferred;
import io.chronosnexus.scheduling.Spacecraft;
import io.chronosnexus.supply.SupplyPlanner;
import io.chronosnexus.supply.StockForecast;

final class SimulationState {
    final FleetState fleet;
    final List<Assignment> pending;
    final List<Assignment> occupied = new ArrayList<>();
    private final List<Assignment> completed = new ArrayList<>();
    private final List<Deferred> deferred;
    private final Set<String> supplyMissions = new HashSet<>();
    private long supplyNumber;

    SimulationState(Schedule schedule, List<Spacecraft> ships) {
        fleet = new FleetState(ships);
        pending = new ArrayList<>(schedule.assignments());
        deferred = new ArrayList<>(schedule.deferred());
    }

    void advance(double hour) {
        var iterator = pending.iterator();
        while (iterator.hasNext()) {
            Assignment plan = iterator.next();
            if (plan.arrival() < hour || (plan.arrival() == hour && plan.departure() < hour)) {
                fleet.complete(plan);
                completed.add(plan);
                iterator.remove();
            }
        }
        occupied.removeIf(plan -> plan.arrival() <= hour);
    }

    void interrupt(Assignment plan, GalaxyEvent event) {
        if (!(event instanceof GalaxyEvent.ShipLoss loss && loss.shipId().equals(plan.spacecraftId()))) {
            fleet.interrupt(plan, event.hour());
            for (var leg : plan.delivery()) {
                if (leg.departure() < event.hour() && leg.arrival() > event.hour()) {
                    occupied.add(new Assignment(plan.mission(), plan.spacecraftId(), leg.departure(),
                            leg.arrival(), leg.route().fuelCost(), List.of(), List.of(leg)));
                }
            }
        }
        deferred.add(new Deferred(plan.mission(), Schedule.Reason.INTERRUPTED));
    }

    void reconsiderDeferred(double hour, boolean retry, Set<String> retired, List<Mission> candidates) {
        var iterator = deferred.iterator();
        while (iterator.hasNext()) {
            Deferred item = iterator.next();
            if (retired.contains(item.mission().id())) {
                iterator.remove();
            } else if (retry && item.reason() != Schedule.Reason.INTERRUPTED && item.mission().deadline() >= hour) {
                candidates.add(item.mission());
                iterator.remove();
            }
        }
    }

    void retireSupply(GalaxyEvent.ProductionChange change, PlanIndex index,
            Set<Assignment> affected, Set<String> retired) {
        for (Assignment plan : index.forResource(change.resource())) {
            if (supplyMissions.contains(plan.mission().id()) && PlanIndex.start(plan) >= change.hour()) {
                affected.add(plan);
                retired.add(plan.mission().id());
            }
        }
        for (Deferred item : deferred) {
            if (supplyMissions.contains(item.mission().id()) && item.mission().resource().equals(change.resource())
                    && item.reason() != Schedule.Reason.INTERRUPTED) {
                retired.add(item.mission().id());
            }
        }
    }

    void proposeSupply(GalaxyEvent.ProductionChange change, SupplyPlanner supply, List<StockForecast> forecasts,
            List<Mission> candidates, Set<String> ids) {
        for (var shipment : supply.plan(forecasts, change.horizonDays())) {
            String id;
            do {
                id = "supply-" + ++supplyNumber;
            } while (!ids.add(id));
            supplyMissions.add(id);
            var mission = Mission.fromSupply(id, shipment, change.priority(), supply.importance(shipment.resource()), 0);
            candidates.add(new Mission(id, mission.from(), mission.to(), mission.resource(), mission.cargo(),
                    change.hour() + mission.deadline(), mission.priority(), mission.importance(),
                    mission.minimumReliability()));
        }
    }

    void update(List<Assignment> retained, Schedule updated) {
        pending.clear();
        pending.addAll(retained);
        pending.addAll(updated.assignments());
        deferred.addAll(updated.deferred());
    }

    Schedule result() {
        var assignments = new ArrayList<>(completed);
        assignments.addAll(pending);
        return new Schedule(assignments, deferred);
    }
}
