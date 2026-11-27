package io.chronosnexus.scenario;

import java.io.IOException;
import java.io.LineNumberReader;

import io.chronosnexus.graph.GalaxyGraph;
import io.chronosnexus.scheduling.Mission;

final class ScenarioRows {
    record Row(String source, int[] bounds, int line) {
        String type() {
            return text(0);
        }

        String text(int index) {
            return source.substring(bounds[2 * index], bounds[2 * index + 1]);
        }

        double number(int index) {
            int start = bounds[2 * index];
            int end = bounds[2 * index + 1];
            // Short unsigned integers fit exactly in a double.
            if (end - start <= 9) {
                int number = 0;
                int i = start;
                while (i < end) {
                    int digit = source.charAt(i) - '0';
                    if (digit < 0 || digit > 9) {
                        break;
                    }
                    number = number * 10 + digit;
                    i++;
                }
                if (i == end) {
                    return number;
                }
            }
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
            if (bounds.length / 2 == count + 1) {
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
            if (bounds.length / 2 != count + 1) {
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
            return readFields(line, reader.getLineNumber());
        }
        return null;
    }

    private static Row readFields(String source, int line) {
        int count = 1;
        for (int i = source.indexOf('|'); i >= 0; i = source.indexOf('|', i + 1)) {
            count++;
        }
        int[] bounds = new int[2 * count];
        int start = 0;
        for (int i = 0; i < count; i++) {
            int separator = i == count - 1 ? source.length() : source.indexOf('|', start);
            int end = separator;
            while (start < end && Character.isWhitespace(source.charAt(start))) {
                start++;
            }
            while (end > start && Character.isWhitespace(source.charAt(end - 1))) {
                end--;
            }
            if (start == end) {
                throw new IllegalArgumentException("Line " + line + ": empty value");
            }
            bounds[2 * i] = start;
            bounds[2 * i + 1] = end;
            start = separator + 1;
        }
        return new Row(source, bounds, line);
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
