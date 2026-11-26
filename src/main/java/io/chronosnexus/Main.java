package io.chronosnexus;

import java.io.IOException;
import java.nio.file.Path;

import io.chronosnexus.scenario.ScenarioReader;
import io.chronosnexus.scenario.ScenarioReport;
import io.chronosnexus.simulation.Simulation.Replanning;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        if (args.length == 0) {
            System.out.println("Chronos Nexus");
            return;
        }
        if (args.length > 2 || (args.length == 2 && !args[1].equals("--full"))) {
            throw new IllegalArgumentException("Usage: Chronos Nexus <scenario-file> [--full]");
        }
        try {
            var scenario = new ScenarioReader().read(Path.of(args[0]));
            ScenarioReport.write(scenario, args.length == 2 ? Replanning.FULL : Replanning.LOCAL, System.out);
        } catch (IOException e) {
            throw new IllegalArgumentException("Could not read scenario: " + args[0], e);
        }
    }
}
