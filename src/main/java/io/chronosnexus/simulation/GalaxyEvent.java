package io.chronosnexus.simulation;

import java.util.List;
import java.util.Objects;

import io.chronosnexus.scheduling.Mission;
import io.chronosnexus.supply.StockForecast;

public sealed interface GalaxyEvent {
    double hour();

    record RouteStatus(double hour, String routeId, boolean available) implements GalaxyEvent {
        public RouteStatus {
            checkHour(hour);
            Objects.requireNonNull(routeId);
        }
    }

    record ShipLoss(double hour, String shipId) implements GalaxyEvent {
        public ShipLoss {
            checkHour(hour);
            Objects.requireNonNull(shipId);
        }
    }

    record UrgentMission(double hour, Mission mission) implements GalaxyEvent {
        public UrgentMission {
            checkHour(hour);
            Objects.requireNonNull(mission);
        }
    }

    // Forecasts are snapshots at the event, including any already committed inbound cargo.
    record ProductionChange(double hour, String resource, List<StockForecast> forecasts,
            double horizonDays, int priority) implements GalaxyEvent {
        public ProductionChange {
            checkHour(hour);
            checkHour(horizonDays);
            Objects.requireNonNull(resource);
            forecasts = List.copyOf(forecasts);
            if (priority < 0 || forecasts.stream().anyMatch(f -> !f.stock().resource().equals(resource))) {
                throw new IllegalArgumentException("Invalid production change");
            }
        }
    }

    private static void checkHour(double hour) {
        if (!Double.isFinite(hour) || hour < 0) {
            throw new IllegalArgumentException("Time must be finite and nonnegative");
        }
    }
}
