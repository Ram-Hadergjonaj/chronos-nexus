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
        var state = new SimulationState(scheduler.schedule(missions, ships), ships);
        var ordered = new ArrayList<>(events);
        ordered.sort(Comparator.comparingDouble(GalaxyEvent::hour));
        var changes = new ArrayList<SimulationResult.Change>();
        var ids = new HashSet<String>();
        for (Mission mission : missions) {
            ids.add(mission.id());
        }

        for (GalaxyEvent event : ordered) {
            state.advance(event.hour());
            long started = System.nanoTime();
            var index = new PlanIndex(state.pending);
            var affected = new HashSet<Assignment>();
            var retired = new HashSet<String>();
            var candidates = new ArrayList<Mission>();
            boolean retry = handle(event, state, index, affected, retired, candidates, ids);
            if (mode == Replanning.FULL) {
                for (Assignment plan : state.pending) {
                    if (PlanIndex.start(plan) >= event.hour()) {
                        affected.add(plan);
                    }
                }
            }

            var retained = new ArrayList<Assignment>();
            var interrupted = new ArrayList<String>();
            var changedShips = new HashSet<String>();
            for (Assignment plan : state.pending) {
                if (affected.contains(plan)) {
                    changedShips.add(plan.spacecraftId());
                }
                if (!changedShips.contains(plan.spacecraftId())) {
                    retained.add(plan);
                } else if (PlanIndex.start(plan) < event.hour()) {
                    state.interrupt(plan, event);
                    interrupted.add(plan.mission().id());
                } else if (!retired.contains(plan.mission().id())) {
                    candidates.add(plan.mission());
                }
            }
            state.reconsiderDeferred(event.hour(), retry || mode == Replanning.FULL, retired, candidates);
            var updated = candidates.isEmpty() ? new Schedule(List.of(), List.of())
                    : replan(candidates, retained, state, event.hour());
            state.update(retained, updated);
            changes.add(new SimulationResult.Change(event.hour(),
                    retained.stream().map(plan -> plan.mission().id()).toList(),
                    candidates.stream().map(Mission::id).toList(), interrupted,
                    updated.assignments().size(), System.nanoTime() - started));
        }
        return new SimulationResult(state.result(), changes);
    }

    private Schedule replan(List<Mission> candidates, List<Assignment> retained,
            SimulationState state, double hour) {
        var occupied = new ArrayList<>(retained);
        occupied.addAll(state.occupied);
        return scheduler.schedule(candidates, state.fleet.availableAfter(retained, hour), occupied);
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
            state.replaceSupply(change, supply, index, affected, retired, candidates, ids);
        }
        return false;
    }
}
