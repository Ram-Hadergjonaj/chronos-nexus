package io.chronosnexus.simulation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.scheduling.Mission;
import io.chronosnexus.scheduling.MissionScheduler;
import io.chronosnexus.scheduling.Schedule;
import io.chronosnexus.scheduling.Schedule.Assignment;
import io.chronosnexus.scheduling.Spacecraft;
import io.chronosnexus.supply.SupplyPlanner;
import io.chronosnexus.supply.Stock;

public final class Simulation {
    public enum Replanning { LOCAL, FULL }

    private final GalaxyGraph graph;
    private final MissionScheduler scheduler;
    private final SupplyPlanner supply;

    public Simulation(GalaxyGraph graph, MissionScheduler scheduler, SupplyPlanner supply) {
        this.graph = graph;
        this.scheduler = scheduler;
        this.supply = supply;
    }

    public SimulationResult run(List<Mission> missions, List<Spacecraft> ships,
            List<GalaxyEvent> events, Replanning mode) {
        return simulate(missions, ships, events, mode, null, 0);
    }

    public SimulationResult run(List<Mission> missions, List<Spacecraft> ships,
            List<GalaxyEvent> events, Replanning mode, List<Stock> stocks, double horizon) {
        return simulate(missions, ships, events, mode, new Inventory(stocks), horizon);
    }

    private SimulationResult simulate(List<Mission> missions, List<Spacecraft> ships,
            List<GalaxyEvent> events, Replanning mode, Inventory inventory, double horizon) {
        var state = new SimulationState(schedule(missions, ships, List.of(), inventory), ships);
        var ordered = new ArrayList<>(events);
        ordered.sort(Comparator.comparingDouble(GalaxyEvent::hour));
        var changes = new ArrayList<SimulationResult.Change>();
        var interruptions = new ArrayList<SimulationResult.InterruptedTravel>();
        var lossTimes = new java.util.HashMap<String, Double>();
        for (GalaxyEvent event : ordered) {
            if (event instanceof GalaxyEvent.ShipLoss loss) {
                lossTimes.put(loss.shipId(), loss.hour());
            }
        }
        var ids = new HashSet<String>();
        for (Mission mission : missions) {
            ids.add(mission.id());
        }

        for (GalaxyEvent event : ordered) {
            state.advance(event.hour());
            if (inventory != null) {
                inventory.advance(event.hour(), false);
            }
            horizon = Math.max(horizon, event.hour());
            long started = System.nanoTime();
            var index = new PlanIndex(state.pending);
            var affected = new HashSet<Assignment>();
            var retired = new HashSet<String>();
            var candidates = new ArrayList<Mission>();
            boolean retry = handle(event, state, index, affected, retired, candidates, ids);
            if (inventory != null && event instanceof GalaxyEvent.ProductionChange change) {
                inventory.updateProduction(change.forecasts());
            }
            if (mode == Replanning.FULL) {
                for (Assignment plan : state.pending) {
                    if (PlanIndex.start(plan) >= event.hour()) {
                        affected.add(plan);
                    }
                }
            }

            var retained = new ArrayList<Assignment>();
            var interrupted = new ArrayList<String>();
            var removed = affectedPlans(state.pending, affected, inventory);
            for (Assignment plan : state.pending) {
                if (!removed.contains(plan.mission().id())) {
                    retained.add(plan);
                    continue;
                }
                if (inventory != null) {
                    inventory.release(plan.mission().id());
                }
                if (PlanIndex.start(plan) < event.hour()) {
                    double stopped = event.hour();
                    for (var leg : PlanIndex.legs(plan)) {
                        if (leg.departure() < event.hour()) {
                            stopped = Math.max(stopped, leg.arrival());
                        }
                    }
                    stopped = Math.min(stopped, lossTimes.getOrDefault(plan.spacecraftId(), Double.POSITIVE_INFINITY));
                    interruptions.add(new SimulationResult.InterruptedTravel(plan, event.hour(), stopped));
                    horizon = Math.max(horizon, stopped);
                    state.interrupt(plan, event);
                    interrupted.add(plan.mission().id());
                } else if (!retired.contains(plan.mission().id())) {
                    candidates.add(plan.mission());
                }
            }
            if (event instanceof GalaxyEvent.ProductionChange change) {
                var forecasts = inventory == null ? change.forecasts() : inventory.forecasts(change.resource(), event.hour());
                state.proposeSupply(change, supply, forecasts, candidates, ids);
            }
            state.reconsiderDeferred(event.hour(), retry || mode == Replanning.FULL, retired, candidates);
            var updated = candidates.isEmpty() ? new Schedule(List.of(), List.of())
                    : replan(candidates, retained, state, event.hour(), inventory);
            state.update(retained, updated);
            changes.add(new SimulationResult.Change(event.hour(),
                    retained.stream().map(plan -> plan.mission().id()).toList(),
                    candidates.stream().map(Mission::id).toList(), interrupted,
                    updated.assignments().size(), System.nanoTime() - started));
        }
        var result = state.result();
        if (inventory != null) {
            for (Assignment plan : result.assignments()) {
                horizon = Math.max(horizon, plan.arrival());
            }
            inventory.advance(horizon, true);
        }
        return new SimulationResult(result, changes, inventory == null ? null : inventory.cargo(), interruptions);
    }

    private static Set<String> affectedPlans(List<Assignment> pending, Set<Assignment> affected, Inventory inventory) {
        var removed = new HashSet<String>();
        for (Assignment plan : affected) {
            removed.add(plan.mission().id());
        }
        int before;
        do {
            before = removed.size();
            var ships = new HashSet<String>();
            for (Assignment plan : pending) {
                if (removed.contains(plan.mission().id())) {
                    ships.add(plan.spacecraftId());
                }
                if (ships.contains(plan.spacecraftId())) {
                    removed.add(plan.mission().id());
                }
            }
            if (inventory != null) {
                removed.addAll(inventory.conflictingPlans(removed));
            }
        } while (before != removed.size());
        return removed;
    }

    private Schedule replan(List<Mission> candidates, List<Assignment> retained,
            SimulationState state, double hour, Inventory inventory) {
        var occupied = new ArrayList<>(retained);
        occupied.addAll(state.occupied);
        return schedule(candidates, state.fleet.availableAfter(retained, hour), occupied, inventory);
    }

    private Schedule schedule(List<Mission> candidates, List<Spacecraft> fleet,
            List<Assignment> occupied, Inventory inventory) {
        return inventory == null ? scheduler.schedule(candidates, fleet, occupied)
                : scheduler.scheduleWithStableChecks(candidates, fleet, occupied, inventory::canReserve, inventory::reserve, inventory::pickupHours);
    }

    private boolean handle(GalaxyEvent event, SimulationState state, PlanIndex index,
            Set<Assignment> affected, Set<String> retired, List<Mission> candidates, Set<String> ids) {
        if (event instanceof GalaxyEvent.RouteStatus status) {
            graph.setRouteAvailable(status.routeId(), status.available());
            if (status.available()) {
                // An opened route can improve a plan that never used it.
                state.pending.stream().filter(plan -> PlanIndex.start(plan) >= event.hour())
                        .forEach(affected::add);
            } else {
                for (Assignment plan : index.onRoute(status.routeId())) {
                    if (PlanIndex.legs(plan).stream().anyMatch(leg -> leg.departure() >= event.hour()
                            && leg.route().id().equals(status.routeId()))) {
                        affected.add(plan);
                    }
                }
            }
            return status.available();
        }
        if (event instanceof GalaxyEvent.ShipLoss loss) {
            state.fleet.remove(loss.shipId());
            state.occupied.removeIf(reservation -> reservation.spacecraftId().equals(loss.shipId()));
            affected.addAll(index.onShip(loss.shipId()));
        } else if (event instanceof GalaxyEvent.UrgentMission urgent) {
            if (!ids.add(urgent.mission().id())) {
                throw new IllegalArgumentException("Duplicate mission: " + urgent.mission().id());
            }
            candidates.add(urgent.mission());
            state.pending.stream().filter(plan -> PlanIndex.start(plan) >= event.hour()
                    && plan.mission().priority() < urgent.mission().priority()).forEach(affected::add);
        } else if (event instanceof GalaxyEvent.ProductionChange change) {
            state.retireSupply(change, index, affected, retired);
            return true;
        }
        return false;
    }
}
