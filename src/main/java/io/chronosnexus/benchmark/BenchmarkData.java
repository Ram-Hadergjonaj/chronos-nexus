package io.chronosnexus.benchmark;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.graph.Location;
import io.chronosnexus.graph.Route;
import io.chronosnexus.scheduling.Mission;
import io.chronosnexus.scheduling.Spacecraft;
import io.chronosnexus.simulation.GalaxyEvent;

record BenchmarkData(GalaxyGraph graph, List<Mission> missions, List<Spacecraft> fleet,
        List<GalaxyEvent> events) {
    static final long SEED = 17;

    enum Size {
        SMALL(100, 500, 50), MEDIUM(1_000, 10_000, 500),
        LARGE(10_000, 100_000, 5_000), EXTREME(100_000, 1_000_000, 50_000);

        final int planets;
        final int routes;
        final int missions;

        Size(int planets, int routes, int missions) {
            this.planets = planets;
            this.routes = routes;
            this.missions = missions;
        }
    }

    static BenchmarkData create(Size size, boolean reopening) {
        var graph = new GalaxyGraph();
        var random = new Random(SEED);
        var ids = new String[size.planets];
        var data = new Location.PlanetData(1000, Map.of(), Map.of(), Map.of(), 1, 1, 1);
        for (int i = 0; i < ids.length; i++) {
            ids[i] = "P" + i;
            graph.addLocation(new Location(ids[i], Location.Kind.PLANET, i, 0, 0, data));
        }

        var fleet = new ArrayList<Spacecraft>();
        for (int lane = 0; lane < 2; lane++) {
            int start = lane * 3;
            String a = ids[start];
            String b = ids[start + 1];
            String via = ids[start + 2];
            add(graph, "direct-" + lane, a, b, 1, 1, lane != 0 || !reopening);
            add(graph, "return-" + lane, b, a, 1, 1, true);
            add(graph, "first-" + lane, a, via, 1, 1, true);
            add(graph, "second-" + lane, via, b, 1, 1, true);
            int fuel = 2 * size.missions;
            fleet.add(new Spacecraft("S" + lane, a, 10, fuel, fuel, 1, 5, 1, 1));
        }
        // Background links grow the graph while the ships operate on two supply lanes.
        for (int i = 8; i < size.routes; i++) {
            int from = random.nextInt(ids.length);
            int to = (from + 1 + random.nextInt(ids.length - 1)) % ids.length;
            add(graph, "R" + i, ids[from], ids[to], 2 + random.nextInt(8), 1_000_000, true);
        }

        var missions = new ArrayList<Mission>();
        for (int i = 0; i < size.missions; i++) {
            int start = (i % 2) * 3;
            boolean outbound = (i / 2) % 2 == 0;
            missions.add(new Mission("M" + i, ids[start + (outbound ? 0 : 1)],
                    ids[start + (outbound ? 1 : 0)], "food", 1, 10 + 2.0 * i, 1, 0, 0));
        }
        return new BenchmarkData(graph, List.copyOf(missions), List.copyOf(fleet),
                List.of(new GalaxyEvent.RouteStatus(1, "direct-0", reopening)));
    }

    private static void add(GalaxyGraph graph, String id, String from, String to,
            double time, double fuel, boolean open) {
        graph.addRoute(new Route(id, from, to, Route.Kind.STANDARD, 1, time, fuel, 0, 10, 1, open));
    }
}
