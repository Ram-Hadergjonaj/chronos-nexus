package io.chronosnexus.scenario;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryType;
import java.util.HashMap;

import io.chronosnexus.infrastructure.ConstructionPlan;
import io.chronosnexus.infrastructure.ConstructionPlanner;
import io.chronosnexus.routing.CostProfile;
import io.chronosnexus.routing.RoutePlanner;
import io.chronosnexus.scheduling.MissionScheduler;
import io.chronosnexus.simulation.GalaxyEvent;
import io.chronosnexus.simulation.Simulation;
import io.chronosnexus.simulation.SimulationResult;
import io.chronosnexus.supply.SupplyPlanner;

record ScenarioRun(ConstructionPlan construction, SimulationResult simulation,
        ResourceReport resources, RoutePlanner.SearchStats search, double score, double horizon,
        double distance, double fuel, double risk, double transport, long nanos, long heapPeak) {
    static ScenarioRun execute(Scenario scenario, Simulation.Replanning mode) {
        long start = System.nanoTime();
        var original = new HashMap<String, Boolean>();
        for (var event : scenario.events()) {
            if (event instanceof GalaxyEvent.RouteStatus change) {
                original.computeIfAbsent(change.routeId(), id -> scenario.graph().findRoute(id).orElseThrow().available());
            }
        }
        try {
            return simulate(scenario, mode, start);
        } finally {
            original.forEach(scenario.graph()::setRouteAvailable);
        }
    }

    private static ScenarioRun simulate(Scenario scenario, Simulation.Replanning mode, long start) {
        var routes = new RoutePlanner(scenario.graph());
        var profile = new CostProfile(0, 1, 0, 1, 1, scenario.delayFactor(), new CostProfile.Scales(1, 1, 1));
        var construction = new ConstructionPlanner(scenario.impactWeights())
                .plan(scenario.facilities(), scenario.budget());
        double horizon = scenario.supplyDays() * 24;
        for (var facility : construction.facilities()) {
            horizon = Math.max(horizon, facility.constructionHours());
        }
        var simulation = new Simulation(scenario.graph(), new MissionScheduler(routes, scenario.delayFactor()),
                new SupplyPlanner(routes, profile, scenario.resourceImportance()))
                .run(scenario.missions(), scenario.fleet(), ScenarioEvents.withConstruction(scenario, construction), mode, scenario.stocks(), horizon);

        return evaluate(scenario, construction, simulation, routes.searchStats(), horizon, start);
    }

    static ScenarioRun evaluate(Scenario scenario, ConstructionPlan construction, SimulationResult simulation,
            RoutePlanner.SearchStats search, double horizon, long start) {
        var operatingCost = new HashMap<String, Double>();
        scenario.fleet().forEach(ship -> operatingCost.put(ship.id(), ship.operatingCost()));
        double distance = 0;
        double fuel = 0;
        double risk = 0;
        double transport = 0;
        for (var event : scenario.events()) {
            horizon = Math.max(horizon, event.hour());
        }
        for (var plan : simulation.schedule().assignments()) {
            horizon = Math.max(horizon, plan.arrival());
            fuel += plan.fuelUsed();
            double startHour = plan.departure();
            if (!plan.repositioning().isEmpty()) {
                startHour = plan.repositioning().get(0).departure();
            }
            transport += (plan.arrival() - startHour) * operatingCost.get(plan.spacecraftId());
            for (var leg : plan.repositioning()) {
                distance += leg.route().distance();
                risk += leg.route().risk();
            }
            for (var leg : plan.delivery()) {
                distance += leg.route().distance();
                risk += leg.route().risk();
            }
        }
        for (var interrupted : simulation.interruptions()) {
            var plan = interrupted.assignment();
            double startHour = plan.repositioning().isEmpty() ? plan.departure() : plan.repositioning().get(0).departure();
            horizon = Math.max(horizon, interrupted.stoppedAt());
            transport += (interrupted.stoppedAt() - startHour) * operatingCost.get(plan.spacecraftId());
            var legs = new java.util.ArrayList<>(plan.repositioning());
            legs.addAll(plan.delivery());
            for (var leg : legs) {
                if (leg.departure() >= interrupted.interruptedAt()) {
                    break;
                }
                double fraction = leg.arrival() <= interrupted.stoppedAt() ? 1
                        : (interrupted.stoppedAt() - leg.departure()) / (leg.arrival() - leg.departure());
                distance += leg.route().distance() * fraction;
                fuel += leg.route().fuelCost() * fraction;
                risk += leg.route().risk() * fraction;
            }
        }
        var resources = ResourceReport.from(scenario, simulation.cargo(), construction);

        var weights = scenario.scoreWeights();
        double score = weights.survival() * resources.survival() + weights.security() * resources.security()
                + weights.development() * construction.totalValue()
                + weights.missions() * simulation.cargo().completed()
                - weights.transport() * transport - weights.waste() * resources.waste()
                - weights.failures() * failedMissions(simulation) - weights.risk() * risk
                - weights.energy() * fuel - weights.search() * search.states();
        long heapPeak = 0;
        for (var pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() == MemoryType.HEAP) {
                heapPeak += pool.getPeakUsage().getUsed();
            }
        }
        return new ScenarioRun(construction, simulation, resources, search, score, horizon,
                distance, fuel, risk, transport, System.nanoTime() - start, heapPeak);
    }

    static int failedMissions(SimulationResult simulation) {
        return simulation.schedule().deferred().size()
                + simulation.schedule().assignments().size() - simulation.cargo().completed();
    }
}
