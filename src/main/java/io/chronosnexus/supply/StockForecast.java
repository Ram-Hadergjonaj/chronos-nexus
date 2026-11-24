package io.chronosnexus.supply;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;

public final class StockForecast {
    private final Stock stock;
    private final List<ReservedDelivery> deliveries;

    public StockForecast(Stock stock, List<ReservedDelivery> deliveries) {
        this.stock = stock;
        this.deliveries = new ArrayList<>(deliveries);
        this.deliveries.sort(Comparator.comparingDouble(ReservedDelivery::arrivalDay));
    }

    public Stock stock() {
        return stock;
    }

    StockForecast dispatch(double amount) {
        return new StockForecast(stock.afterDispatch(amount), deliveries);
    }

    StockForecast reserve(ReservedDelivery delivery) {
        var updated = new ArrayList<>(deliveries);
        updated.add(delivery);
        return new StockForecast(stock, updated);
    }

    double shipmentLimit(double arrival, double horizon) {
        double amount = amountAt(arrival);
        double balance = amount;
        double day = arrival;
        double room = stock.capacity() - amount;
        double absorbed = 0;
        double needed = stock.reserve() - balance;
        for (ReservedDelivery delivery : deliveries) {
            if (delivery.arrivalDay() <= arrival) {
                continue;
            }
            double days = delivery.arrivalDay() - day;
            if (delivery.arrivalDay() <= horizon) {
                // Keep unmet demand in the balance so an empty store does not hide it.
                balance += days * stock.dailyChange();
                needed = Math.max(needed, stock.reserve() - balance);
                balance = Math.min(stock.capacity(), balance + delivery.amount());
            } else if (day <= horizon) {
                needed = Math.max(needed, stock.reserve() - balance - (horizon - day) * stock.dailyChange());
            }
            double beforeDelivery = amount + days * stock.dailyChange();
            absorbed += Math.max(0, -beforeDelivery);
            amount = Math.min(stock.capacity(),
                    Math.max(0, beforeDelivery) + delivery.amount());
            room = Math.min(room, absorbed + stock.capacity() - amount);
            day = delivery.arrivalDay();
        }
        if (day <= horizon) {
            needed = Math.max(needed, stock.reserve() - balance - (horizon - day) * stock.dailyChange());
        }
        return Math.max(0, Math.min(needed, room));
    }

    public OptionalDouble shortageDay() {
        double day = 0;
        double amount = stock.amount();
        for (ReservedDelivery delivery : deliveries) {
            double shortage = shortageFrom(day, amount);
            if (shortage < delivery.arrivalDay()) {
                return OptionalDouble.of(shortage);
            }
            amount = Math.min(stock.capacity(),
                    advance(amount, delivery.arrivalDay() - day) + delivery.amount());
            day = delivery.arrivalDay();
        }
        double shortage = shortageFrom(day, amount);
        return Double.isFinite(shortage) ? OptionalDouble.of(shortage) : OptionalDouble.empty();
    }

    public double amountAt(double day) {
        Stock.checkAmount(day);
        double lastDay = 0;
        double amount = stock.amount();
        for (ReservedDelivery delivery : deliveries) {
            if (delivery.arrivalDay() > day) {
                break;
            }
            amount = Math.min(stock.capacity(),
                    advance(amount, delivery.arrivalDay() - lastDay) + delivery.amount());
            lastDay = delivery.arrivalDay();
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
        return Math.max(0, Math.min(stock.capacity(), amount + days * stock.dailyChange()));
    }
}
