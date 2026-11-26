package io.chronosnexus.supply;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;

public final class StockForecast {
    private final Stock stock;
    private final List<Change> changes;

    public record Change(double day, double amount) {
        public Change {
            Stock.checkAmount(day);
            if (!Double.isFinite(amount)) {
                throw new IllegalArgumentException("Stock change must be finite");
            }
        }
    }

    public StockForecast(Stock stock, List<ReservedDelivery> deliveries) {
        this(deliveries.stream().map(delivery -> new Change(delivery.arrivalDay(), delivery.amount())).toList(),
                stock);
    }

    public static StockForecast withChanges(Stock stock, List<Change> changes) {
        return new StockForecast(changes, stock);
    }

    private StockForecast(List<Change> changes, Stock stock) {
        this.stock = stock;
        this.changes = new ArrayList<>(changes);
        this.changes.sort(Comparator.comparingDouble(Change::day));
    }

    public Stock stock() {
        return stock;
    }

    StockForecast dispatch(double amount) {
        return new StockForecast(changes, stock.afterDispatch(amount));
    }

    StockForecast reserve(ReservedDelivery delivery) {
        var updated = new ArrayList<>(changes);
        updated.add(new Change(delivery.arrivalDay(), delivery.amount()));
        return new StockForecast(updated, stock);
    }

    double spareThrough(double horizon) {
        double day = 0;
        double amount = stock.amount();
        double minimum = amount;
        for (Change change : changes) {
            horizon = Math.max(horizon, change.day());
            amount = advance(amount, change.day() - day);
            minimum = Math.min(minimum, amount);
            amount = clamp(amount + change.amount());
            minimum = Math.min(minimum, amount);
            day = change.day();
        }
        return Math.max(0, Math.min(minimum, advance(amount, horizon - day)) - stock.reserve());
    }

    double shipmentLimit(double arrival, double horizon) {
        double amount = amountAt(arrival);
        double balance = amount;
        double day = arrival;
        double room = stock.capacity() - amount;
        double absorbed = 0;
        double needed = stock.reserve() - balance;
        for (Change change : changes) {
            if (change.day() <= arrival) {
                continue;
            }
            double days = change.day() - day;
            if (change.day() <= horizon) {
                // Keep unmet demand in the balance so an empty store does not hide it.
                balance += days * stock.dailyChange();
                needed = Math.max(needed, stock.reserve() - balance);
                balance = Math.min(stock.capacity(), balance + change.amount());
                needed = Math.max(needed, stock.reserve() - balance);
            } else if (day <= horizon) {
                needed = Math.max(needed, stock.reserve() - balance - (horizon - day) * stock.dailyChange());
            }
            double beforeDelivery = amount + days * stock.dailyChange();
            absorbed += Math.max(0, -beforeDelivery);
            amount = clamp(Math.max(0, beforeDelivery) + change.amount());
            room = Math.min(room, absorbed + stock.capacity() - amount);
            day = change.day();
        }
        if (day <= horizon) {
            needed = Math.max(needed, stock.reserve() - balance - (horizon - day) * stock.dailyChange());
        }
        return Math.max(0, Math.min(needed, room));
    }

    public OptionalDouble shortageDay() {
        double day = 0;
        double amount = stock.amount();
        for (Change change : changes) {
            double shortage = shortageFrom(day, amount);
            if (shortage < change.day()) {
                return OptionalDouble.of(shortage);
            }
            amount = clamp(advance(amount, change.day() - day) + change.amount());
            day = change.day();
        }
        double shortage = shortageFrom(day, amount);
        return Double.isFinite(shortage) ? OptionalDouble.of(shortage) : OptionalDouble.empty();
    }

    public double amountAt(double day) {
        Stock.checkAmount(day);
        double lastDay = 0;
        double amount = stock.amount();
        for (Change change : changes) {
            if (change.day() > day) {
                break;
            }
            amount = clamp(advance(amount, change.day() - lastDay) + change.amount());
            lastDay = change.day();
        }
        return advance(amount, day - lastDay);
    }

    private double shortageFrom(double day, double amount) {
        if (amount < stock.reserve()) {
            return day;
        }
        if (stock.dailyChange() < 0) {
            return day + (amount - stock.reserve()) / -stock.dailyChange();
        }
        return Double.POSITIVE_INFINITY;
    }

    private double advance(double amount, double days) {
        return clamp(amount + days * stock.dailyChange());
    }

    private double clamp(double amount) {
        return Math.max(0, Math.min(stock.capacity(), amount));
    }
}
