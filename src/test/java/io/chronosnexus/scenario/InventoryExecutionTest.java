package io.chronosnexus.scenario;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.chronosnexus.scheduling.Schedule.Reason;
import io.chronosnexus.simulation.Simulation.Replanning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryExecutionTest {
    private static final String WORLD = """
            location|A|STATION|0|0|0
            location|B|PLANET|1|0|0|100|0|0|0
            location|C|STATION|2|0|0
            route|AB|A|B|STANDARD|1|1|1|0|100|1|true|0
            route|AC|A|C|STANDARD|1|2|1|0|100|1|true|0
            route|CB|C|B|STANDARD|1|2|1|0|100|1|true|0
            """;

    @TempDir
    Path temp;

    @Test
    void emptyWarehouseCannotProduceASuccessOrReward() throws Exception {
        var result = run("""
                stock|A|food|0|0|0|0|10
                stock|B|food|0|0|1|0|10
                ship|S|A|10|10|10|1|0|1|1
                mission|empty|A|B|food|5|10|1|1|0
                score-weights|0|0|0|10|0|0|1|0|0|0
                """);

        assertEquals(0, result.resources().delivered());
        assertEquals(0, result.simulation().cargo().completed());
        assertEquals(1, ScenarioRun.failedMissions(result.simulation()));
        assertEquals(-1, result.score());
        assertEquals(Reason.INVENTORY, result.simulation().schedule().deferred().get(0).reason());
    }

    @Test
    void reservationsProtectDonorStockAndReceiverCapacity() throws Exception {
        var result = run("""
                stock|A|food|12|0|0|4|20
                stock|B|food|0|0|0|0|7
                stock|C|food|0|0|0|0|100
                ship|S1|A|10|10|10|1|0|1|1
                ship|S2|A|10|10|10|1|0|1|1
                mission|first|A|B|food|7|10|2|1|0
                mission|overbook|A|C|food|7|10|1|1|0
                mission|overfill|A|B|food|1|10|1|1|0
                """);

        assertEquals(1, result.simulation().cargo().completed());
        assertEquals(7, result.resources().delivered());
        assertEquals(5, result.simulation().cargo().stocks().get(0).amount());
        assertEquals(2, result.simulation().schedule().deferred().size());
    }

    @Test
    void productionChangeUsesEarlierDeliveryAndGeneratesOnlyTheRemainingNeed() throws Exception {
        var result = run("""
                stock|A|food|100|0|0|0|100
                stock|B|food|0|10|10|0|100
                ship|S1|A|100|100|100|1|0|1|1
                ship|S2|A|100|100|100|1|0|1|1
                mission|first|A|B|food|20|10|1|1|0
                production|24|B|food|0|2
                settings|0|3|0
                """);

        assertEquals(1, result.simulation().changes().get(1).assigned());
        assertEquals(2, result.simulation().cargo().completed());
        assertEquals(30, result.resources().delivered(), 1e-9);
    }

    @Test
    void productionForecastIncludesCargoAlreadyCommitted() throws Exception {
        var result = run("""
                stock|A|food|100|0|0|0|100
                stock|B|food|20|10|10|0|100
                ship|S|A|100|100|100|1|30|1|1
                mission|committed|A|B|food|20|40|1|1|0
                production|24|B|food|0|2
                settings|0|3|0
                """);

        assertEquals(0, result.simulation().changes().get(1).assigned());
        assertEquals(1, result.simulation().cargo().completed());
        assertEquals(20, result.resources().delivered());
    }

    @Test
    void reroutingReleasesTheOldReservationBeforeBookingAgain() throws Exception {
        var result = run("""
                stock|A|food|10|0|0|4|10
                stock|B|food|0|0|0|0|6
                ship|S|A|10|10|10|1|2|1|1
                mission|reroute|A|B|food|6|10|1|1|0
                route-status|1|AB|false
                """);

        assertEquals(1, result.simulation().changes().get(0).assigned());
        assertEquals(6, result.resources().delivered());
        assertEquals(4, result.simulation().cargo().stocks().get(0).amount());
        assertEquals(1, result.simulation().cargo().completed());
    }

    @Test
    void productionDropInvalidatesACommitmentThatDependedOnFutureStock() throws Exception {
        var result = run("""
                stock|A|food|4|24|0|4|100
                stock|B|food|0|0|0|0|100
                ship|S|A|10|10|10|1|6|1|1
                mission|future|A|B|food|6|10|1|1|0
                production|1|A|food|0|2
                """);

        assertEquals(java.util.List.of("future"), result.simulation().changes().get(0).reconsidered());
        assertEquals(0, result.simulation().cargo().completed());
        assertEquals(0, result.resources().delivered());
        assertEquals(5, result.simulation().cargo().stocks().get(0).amount());
    }

    @Test
    void shipLossDoesNotDeliverAlreadyLoadedCargo() throws Exception {
        var result = run("""
                stock|A|food|10|0|0|4|10
                stock|B|food|0|0|0|0|6
                route-status|0|AB|false
                ship|S|A|10|10|10|1|1|1|1
                mission|lost|A|B|food|6|10|1|1|0
                ship-loss|2|S
                """);

        assertEquals(0, result.simulation().cargo().completed());
        assertEquals(0, result.resources().delivered());
        assertEquals(0.5, result.distance());
        assertEquals(0.5, result.fuel());
        assertEquals(1, result.transport());
        assertEquals(1, ScenarioRun.failedMissions(result.simulation()));
        assertEquals(6, result.resources().waste());
        assertEquals(4, result.simulation().cargo().stocks().get(0).amount());
        assertTrue(result.simulation().schedule().deferred().stream()
                .anyMatch(item -> item.reason() == Reason.INTERRUPTED));
    }

    @Test
    void countsOnlyAcceptedCargoWhenProductionFillsTheDestinationDuringTransit() throws Exception {
        var result = run("""
                stock|A|food|10|0|0|4|10
                stock|B|food|0|0|0|0|6
                route-status|0|AB|false
                ship|S|A|10|10|10|1|1|1|1
                mission|loaded|A|B|food|6|10|1|1|0
                production|2|B|food|32|2
                """);

        assertEquals(1, result.simulation().schedule().assignments().size());
        assertEquals(2, result.resources().delivered());
        assertEquals(4, result.resources().waste());
        assertEquals(0, result.simulation().cargo().completed());
        assertEquals(1, ScenarioRun.failedMissions(result.simulation()));
    }

    @Test
    void urgentCargoRequiresEveryCapabilityAfterFleetProjection() throws Exception {
        var result = run("""
                stock|A|food|10|0|0|0|20
                stock|B|food|0|0|0|0|20
                ship|fast|A|10|10|10|2|0|1|1|cold
                ship|medic|A|10|10|10|1|0|1|1|cold,medical
                urgent|1|clinic|A|B|food|2|10|1|0|0|medical,cold
                urgent|2|lab|A|B|food|2|10|1|0|0|laboratory
                """);
        assertEquals("medic", result.simulation().schedule().assignments().get(0).spacecraftId());
        assertEquals(Reason.CAPABILITY, result.simulation().schedule().deferred().get(0).reason());
    }

    @Test
    void resourceImportanceChangesWhichSupplyGetsTheOnlyShip() throws Exception {
        String world = """
                stock|A|food|20|0|0|0|20
                stock|B|food|5|0|10|0|20
                stock|A|medicine|20|0|0|0|20
                stock|B|medicine|5|0|10|0|20
                ship|S|A|10|10|10|1|0|1|1
                settings|0|1|0
                """;
        for (String resource : java.util.List.of("medicine", "food")) {
            var result = run(world + "resource|" + resource + "|5\n");
            var plans = result.simulation().schedule().assignments();
            assertEquals(1, plans.size());
            assertEquals(resource, plans.get(0).mission().resource());
            assertEquals(5, plans.get(0).mission().importance());
            assertEquals(5, result.resources().delivered(), 1e-9);
        }
    }

    @Test
    void waitsForNetProductionAndHonorsTheDeadline() throws Exception {
        String records = """
                stock|A|food|2|36|12|2|20
                stock|B|food|0|0|0|0|20
                ship|S|A|10|10|10|1|0|1|1
                mission|wait|A|B|food|6|7|1|0|0
                """;
        var result = run(records);
        var plan = result.simulation().schedule().assignments().get(0);
        assertEquals(6, plan.departure());
        assertEquals(7, plan.arrival());
        assertEquals(6, result.resources().delivered());
        assertEquals(0, run(records.replace("|6|7|", "|6|6.9|")).simulation().cargo().completed());
    }

    @Test
    void waitingPreservesAnEarlierShipsReservedLoad() throws Exception {
        var result = run("""
                stock|A|food|0|24|0|0|10
                stock|B|food|0|0|0|0|20
                ship|one|A|10|10|10|1|0|1|1
                ship|two|A|10|10|10|1|0|1|1
                mission|first|A|B|food|4|5|2|0|0
                mission|second|A|B|food|3|8|1|0|0
                """);
        var plans = result.simulation().schedule().assignments();
        assertEquals(4, plans.get(0).departure());
        assertEquals(7, plans.get(1).departure());
        assertEquals(7, result.resources().delivered());
    }

    private ScenarioRun run(String records) throws Exception {
        var path = temp.resolve("inventory.scenario");
        Files.writeString(path, WORLD + records);
        return ScenarioRun.execute(new ScenarioReader().read(path), Replanning.LOCAL);
    }
}
