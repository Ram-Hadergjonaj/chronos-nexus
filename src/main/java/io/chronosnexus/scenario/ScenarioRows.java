package io.chronosnexus.scenario;

import java.io.IOException;
import java.io.LineNumberReader;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.scheduling.Mission;

final class ScenarioRows {
    record Row(String[] fields, int line) {
        String type() {
            return fields[0];
        }

        String text(int index) {
            return fields[index];
        }

        double number(int index) {
            double value = Double.parseDouble(text(index));
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("Numbers must be finite");
            }
            return value;
        }

        int integer(int index) {
            return Integer.parseInt(text(index));
        }

        long whole(int index) {
            return Long.parseLong(text(index));
        }

        boolean flag(int index) {
            return switch (text(index)) {
                case "true" -> true;
                case "false" -> false;
                default -> throw new IllegalArgumentException("Expected true or false");
            };
        }

        java.util.Set<String> capabilitiesAfter(int count) {
            if (fields.length == count + 1) {
                return java.util.Set.of();
            }
            requireFields(count + 1);
            var capabilities = new java.util.HashSet<String>();
            for (String label : text(count + 1).split(",", -1)) {
                if (label.isBlank() || !capabilities.add(label.strip())) {
                    throw new IllegalArgumentException("Invalid capability list");
                }
            }
            return capabilities;
        }

        void requireFields(int count) {
            if (fields.length != count + 1) {
                throw new IllegalArgumentException(type() + " requires " + count + " values");
            }
        }

        IllegalArgumentException error(RuntimeException cause) {
            return new IllegalArgumentException("Line " + line + ": " + cause.getMessage(), cause);
        }
    }

    static Row next(LineNumberReader reader, boolean definitions) throws IOException {
        String line;
        while ((line = reader.readLine()) != null) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int separator = line.indexOf('|');
            String type = separator < 0 ? line : line.substring(0, separator).strip();
            // Stocks also appear in the second pass to validate their location by line number.
            if (definitions ? !(type.equals("stock") || type.equals("location")) : type.equals("location")) {
                continue;
            }
            String[] fields = line.split("\\|", -1);
            for (int j = 0; j < fields.length; j++) {
                fields[j] = fields[j].strip();
                if (fields[j].isEmpty()) {
                    throw new IllegalArgumentException("Line " + reader.getLineNumber() + ": empty value");
                }
            }
            return new Row(fields, reader.getLineNumber());
        }
        return null;
    }

    static Mission mission(Row row, GalaxyGraph graph, int offset) {
        var required = row.capabilitiesAfter(9 + offset);
        requireLocation(graph, row.text(2 + offset));
        requireLocation(graph, row.text(3 + offset));
        return new Mission(row.text(1 + offset), row.text(2 + offset), row.text(3 + offset),
                row.text(4 + offset), row.number(5 + offset), row.number(6 + offset),
                row.integer(7 + offset), row.integer(8 + offset), row.number(9 + offset), required);
    }

    static void requireLocation(GalaxyGraph graph, String id) {
        if (graph.findLocation(id).isEmpty()) {
            throw new IllegalArgumentException("Unknown location: " + id);
        }
    }

    private ScenarioRows() {
    }
}
