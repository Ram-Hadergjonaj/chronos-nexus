package io.chronosnexus.simulation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.chronosnexus.routing.RoutePlanner;
import io.chronosnexus.scenario.Scenario;
import io.chronosnexus.scheduling.Mission;
import io.chronosnexus.scheduling.MissionScheduler;
import io.chronosnexus.scheduling.Schedule;
import io.chronosnexus.scheduling.Schedule.Assignment;
import io.chronosnexus.scheduling.Spacecraft;

public final class ExactMissionSearch {
    public enum Mode { GREEDY, EXHAUSTIVE, BOUND }
    public record Result(SimulationResult replay, Set<String> completed, double horizon,
            RoutePlanner.SearchStats routing, long replayRoutingStates, int visited, int pruned,
            int pairs, int rejected, boolean proven, long solverNanos) {}

    public static final int BUDGET = 100_000;
    private final Scenario scenario;
    private final List<Mission> missions;
    private final List<Integer> priorities;
    private final int[] upper;
    private final double horizon;
    private final RoutePlanner routes;
    private final MissionScheduler scheduler;
    private final Mode mode;
    private final int budget;
    private int visited, pruned, pairs, rejected;
    private boolean exhausted;
    private List<Assignment> best;
    private int[] bestCounts;

    ExactMissionSearch(Scenario scenario, Mode mode, int budget) {
        this.scenario = scenario;
        this.mode = mode;
        this.budget = budget;
        int edges = scenario.locations().stream().mapToInt(l -> scenario.graph().outgoingRoutes(l.id()).size()).sum();
        if (budget < 1 || budget > BUDGET || scenario.missions().size() > 6 || scenario.fleet().size() > 3
                || scenario.locations().size() > 12 || edges > 36 || !scenario.events().isEmpty()
                || !scenario.facilities().isEmpty()) {
            throw new IllegalArgumentException("Outside static search limits");
        }
        missions = scenario.missions().stream().sorted(Comparator.comparingInt(Mission::priority).reversed()
                .thenComparingDouble(Mission::deadline)
                .thenComparing(Comparator.comparingInt(Mission::importance).reversed())
                .thenComparing(Mission::id)).toList();
        priorities = missions.stream().map(Mission::priority).distinct().toList();
        upper = new int[priorities.size()];
        for (Mission mission : missions) upper[priorities.indexOf(mission.priority())]++;
        horizon = missions.stream().mapToDouble(Mission::deadline).max().orElse(0);
        routes = new RoutePlanner(scenario.graph());
        scheduler = new MissionScheduler(routes, scenario.delayFactor());
    }

    public static Result solve(Scenario scenario, Mode mode) {
        return new ExactMissionSearch(scenario, mode, BUDGET).run();
    }

    Result run() {
        return run(missions);
    }

    Result run(List<Mission> traversalOrder) {
        long start = System.nanoTime();
        var inventory = new Inventory(scenario.stocks());
        var greedy = scheduler.schedule(missions, scenario.fleet(), List.of(), inventory::canReserve,
                inventory::reserve, inventory::pickupHours);
        best = greedy.assignments();
        bestCounts = completedCounts(inventory);
        if (mode != Mode.GREEDY) visit(List.of(), traversalOrder);
        long nanos = System.nanoTime() - start;

        var verifier = new RoutePlanner(scenario.graph());
        var finished = new HashSet<String>();
        var replay = replay(best, verifier, finished);
        if (!Arrays.equals(bestCounts, counts(finished))) throw new IllegalStateException("Completion mismatch");
        return new Result(replay, Set.copyOf(finished), horizon, routes.searchStats(), verifier.searchStats().states(),
                visited, pruned, pairs, rejected, mode != Mode.GREEDY && !exhausted, nanos);
    }

    private int[] counts(Set<String> completed) {
        int[] result = new int[priorities.size()];
        for (Mission mission : missions) {
            if (completed.contains(mission.id())) result[priorities.indexOf(mission.priority())]++;
        }
        return result;
    }

    private int[] completedCounts(Inventory inventory) {
        var completed = new HashSet<String>();
        inventory.advance(horizon, true, completed::add);
        return counts(completed);
    }

    private Inventory reservations(List<Assignment> prefix) {
        var inventory = new Inventory(scenario.stocks());
        for (var plan : prefix) inventory.reserve(plan);
        return inventory;
    }

    private void visit(List<Assignment> prefix, List<Mission> remaining) {
        if (visited == budget) {
            exhausted = true;
            return;
        }
        visited++;
        var result = completedCounts(reservations(prefix));
        if (Arrays.compare(result, bestCounts) > 0) {
            best = List.copyOf(prefix);
            bestCounts = result;
        }
        if (remaining.isEmpty()) return;
        // Every mission is either reserved in the prefix or still available.
        if (mode == Mode.BOUND && Arrays.compare(upper, bestCounts) <= 0) {
            pruned++;
            return;
        }
        var ships = new FleetState(scenario.fleet()).availableAfter(prefix, 0).stream()
                .sorted(Comparator.comparing(Spacecraft::id)).toList();
        for (Mission mission : remaining) {
            var rest = new ArrayList<>(remaining);
            rest.remove(mission);
            for (Spacecraft ship : ships) {
                var inventory = reservations(prefix);
                pairs++;
                var trial = scheduler.schedule(List.of(mission), List.of(ship), prefix,
                        inventory::canReserve, inventory::reserve, inventory::pickupHours);
                if (trial.assignments().isEmpty()) {
                    rejected++;
                    continue;
                }
                var child = new ArrayList<>(prefix);
                child.add(trial.assignments().get(0));
                if (visited == budget && mode == Mode.BOUND && Arrays.compare(upper, bestCounts) <= 0) {
                    pruned++;
                    return;
                }
                visit(child, rest);
                if (exhausted) return;
            }
        }
    }

    SimulationResult replay(List<Assignment> plan, RoutePlanner verifier, Set<String> completed) {
        var check = new MissionScheduler(verifier, scenario.delayFactor());
        var prefix = new ArrayList<Assignment>();
        var inventory = new Inventory(scenario.stocks());
        var fleet = new FleetState(scenario.fleet());
        var assigned = new HashSet<String>();
        for (Assignment expected : plan) {
            if (!missions.contains(expected.mission()) || !assigned.add(expected.mission().id())) {
                throw new IllegalStateException("Unknown or repeated mission");
            }
            var ship = fleet.availableAfter(List.of(), 0).stream()
                    .filter(s -> s.id().equals(expected.spacecraftId())).findFirst().orElseThrow();
            var trial = check.schedule(List.of(expected.mission()), List.of(ship), prefix,
                    inventory::canReserve, a -> {}, inventory::pickupHours);
            if (!trial.assignments().equals(List.of(expected))) {
                throw new IllegalStateException("Replay differs for " + expected.mission().id());
            }
            inventory.reserve(expected);
            fleet.complete(expected);
            prefix.add(expected);
        }
        inventory.advance(horizon, true, completed::add);
        var deferred = missions.stream().filter(m -> !assigned.contains(m.id()))
                .map(m -> new Schedule.Deferred(m, Schedule.Reason.DEFERRED_BY_PLAN)).toList();
        return new SimulationResult(new Schedule(prefix, deferred), List.of(), inventory.cargo(), List.of());
    }
}
