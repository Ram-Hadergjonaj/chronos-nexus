package io.chronosnexus.scenario;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.chronosnexus.simulation.Simulation.Replanning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioReportTest {
    @TempDir
    Path temp;

    @Test
    void readsDistinctRouteNumbersThatShareACacheSlot() throws Exception {
        Path path = temp.resolve("numbers.scenario");
        Files.writeString(path, """
                location|A|STATION|0|0|0
                route|loop|A|A|STANDARD|10|98|10|0|1|1|true|-0.0
                """);
        var route = new ScenarioReader().read(path).graph().findRoute("loop").orElseThrow();
        assertEquals(10.0, route.distance());
        assertEquals(98.0, route.travelTime());
        assertEquals(10.0, route.fuelCost());
        assertEquals(-0.0, route.delayMargin());
    }

    @Test
    void reportsReroutingAndTheExpectedScoreFromAnExternalScenario() throws Exception {
        Path path = temp.resolve("demo.scenario");
        Files.writeString(path, """
                # Route time and event time are in hours.
                location|A|PLANET|0|0|0|100|2|1|3
                location|B|PLANET|1|0|0|50|2|1|3
                location|C|STATION|2|0|0
                route|AB|A|B|WORMHOLE|1|1|1|0|20|1|true|0
                route|AC|A|C|STANDARD|1|2|1|0.1|20|1|true|0
                route|CB|C|B|STANDARD|1|2|1|0.2|20|1|true|0
                stock|A|food|100|0|0|10|120
                stock|B|food|20|0|10|0|100
                ship|S|A|10|10|10|1|2|1|1
                mission|food-1|A|B|food|6|10|2|1|0
                facility|farm|B|FARM|5|4|10|0|0|0
                route-status|1|AB|false
                settings|5|0|1
                score-weights|100|30|1|10|1|1|10|5|1|0
                """);

        var scenario = new ScenarioReader().read(path);
        var first = ScenarioRun.execute(scenario, Replanning.LOCAL);
        var repeated = ScenarioRun.execute(scenario, Replanning.LOCAL);
        org.junit.jupiter.api.Assertions.assertEquals(first.search(), repeated.search());
        assertTrue(scenario.graph().findRoute("AB").orElseThrow().available());
        var output = new ByteArrayOutputStream();
        try (var out = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            ScenarioReport.write(new ScenarioReader().read(path), Replanning.LOCAL, out);
        }
        String report = output.toString(StandardCharsets.UTF_8);
        for (String section : new String[] {"Civilization plan", "Spacecraft assignments",
                "Resource allocation plan", "Mission schedule", "Route selections",
                "Infrastructure construction decisions", "Predicted future shortages",
                "Dynamic replanning decisions", "Civilization score", "Performance statistics"}) {
            assertTrue(report.contains(section), section);
        }
        assertTrue(report.contains("AC@2.00-4.00, CB@4.00-6.00"));
        assertTrue(report.contains("reconsidered=[food-1]"));
        assertTrue(report.contains("resources-delivered=6.00"));
        assertTrue(report.contains("completed-missions=1 failed-missions=0 distance=2.00 fuel=2.00"));
        assertTrue(report.contains("score=142.5000"));
    }

    @Test
    void facilityAddsProductionOnlyAfterCompletion() throws Exception {
        Path path = temp.resolve("farm.scenario");
        Files.writeString(path, """
                location|A|PLANET|0|0|0|100|2|1|3
                stock|A|food|0|0|0|0|100
                facility|farm|A|FARM|5|12|24|0|0|0
                settings|5|1|1
                """);
        var run = ScenarioRun.execute(new ScenarioReader().read(path), Replanning.LOCAL);
        org.junit.jupiter.api.Assertions.assertEquals(12, run.simulation().cargo().stocks().get(0).amount());
    }

    @Test
    void readsForwardReferencesAndKeepsRouteOrderAcrossPasses() throws Exception {
        Path path = temp.resolve("forward.scenario");
        Files.writeString(path, """
                # Definitions may follow the records that use them.
                route |second|A|B|STANDARD|1|2|1|0|20|1|true|0
                mission|m|A|B|food|2|10|1|0|0
                location|A|PLANET|0|0|0|10|1|1|1
                stock|A|food|4|3|0|0|20
                route|first|A|B|STANDARD|1|1|1|0|20|1|true|0
                ship|s|A|4|10|10|1|0|1|1
                stock|B|food|0|0|0|0|20
                location | B |STATION|1|0|0
                """);
        var scenario = new ScenarioReader().read(path);
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of("second", "first"),
                scenario.graph().outgoingRoutes("A").stream().map(route -> route.id()).toList());
        org.junit.jupiter.api.Assertions.assertEquals(3.0,
                scenario.locations().get(0).planetData().production().get("food"));
        var run = ScenarioRun.execute(scenario, Replanning.LOCAL);
        org.junit.jupiter.api.Assertions.assertEquals(2, run.resources().delivered());
    }

    @Test
    void identifiesTheLineWithAnUnknownLocation() throws Exception {
        var path = temp.resolve("invalid.scenario");
        Files.writeString(path, "# invalid stock\nstock|missing|food|1|0|0|0|10\n");

        var error = assertThrows(IllegalArgumentException.class, () -> new ScenarioReader().read(path));
        assertTrue(error.getMessage().contains("Line 2: Unknown location: missing"));
    }
}
