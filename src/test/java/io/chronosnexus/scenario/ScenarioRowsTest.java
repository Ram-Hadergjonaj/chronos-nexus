package io.chronosnexus.scenario;

import java.io.IOException;
import java.io.LineNumberReader;
import java.io.StringReader;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScenarioRowsTest {
    @Test
    void numericFieldsKeepJavaParsingAndRounding() throws IOException {
        for (String token : new String[]{"0", "00017", "999999999", "1000000000", "-0", "+2",
                "0x1.abp2", "1e-320", "0.12345678901234567", "3d"}) {
            var row = read("route|\u2003" + token + "\u2003");
            assertEquals(Double.doubleToRawLongBits(Double.parseDouble(token)),
                    Double.doubleToRawLongBits(row.number(1)), token);
        }
        for (String token : new String[]{"NaN", "Infinity", "1e999", "12x"}) {
            var row = read("route|" + token);
            assertThrows(IllegalArgumentException.class, () -> row.number(1));
        }
    }

    @Test
    void rejectsEmptyFieldsEvenWhenTheyAreNeverAccessed() {
        for (String input : new String[]{"route|x|", "route|\u2003|x", "|x"}) {
            assertEquals("Line 2: empty value",
                    assertThrows(IllegalArgumentException.class, () -> read(input)).getMessage());
        }
    }

    private ScenarioRows.Row read(String input) throws IOException {
        return ScenarioRows.next(new LineNumberReader(new StringReader("# comment\n" + input)), false);
    }
}
