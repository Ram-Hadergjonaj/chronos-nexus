package io.chronosnexus;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MainTest {
    @Test
    void printsStartupMessage() {
        var output = new ByteArrayOutputStream();
        var originalOut = System.out;

        try (var capturedOut = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            System.setOut(capturedOut);
            Main.main(new String[0]);
        } finally {
            System.setOut(originalOut);
        }

        assertEquals("Chronos Nexus" + System.lineSeparator(), output.toString(StandardCharsets.UTF_8));
    }
}
