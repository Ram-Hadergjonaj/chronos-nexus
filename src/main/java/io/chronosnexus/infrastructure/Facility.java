package io.chronosnexus.infrastructure;

import java.util.Objects;

public record Facility(String id, String location, Kind kind, int cost,
        double constructionHours, Impact impact) {
    public enum Kind {
        POWER_PLANT, FARM, HOSPITAL, FACTORY, DEFENSE_SYSTEM, RESEARCH_STATION, SPACEPORT, MINE
    }

    public Facility {
        if (id == null || id.isBlank() || location == null || location.isBlank()) {
            throw new IllegalArgumentException("Facility and location IDs are required");
        }
        if (cost < 0 || !Double.isFinite(constructionHours) || constructionHours < 0) {
            throw new IllegalArgumentException("Invalid construction cost or duration");
        }
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(impact, "impact");
    }
}
