package io.chronosnexus.simulation;

import java.util.Set;
import java.util.TreeSet;

import io.chronosnexus.supply.Stock;

final class InventoryStore {
    record Move(String missionId, double hour, boolean boundaryArrival, long sequence,
            double amount, InventoryStore store)
            implements Comparable<Move> {
        @Override
        public int compareTo(Move other) {
            int time = Double.compare(hour, other.hour);
            if (time != 0) {
                return time;
            }
            int kind = Boolean.compare(other.boundaryArrival, boundaryArrival);
            return kind != 0 ? kind : Long.compare(sequence, other.sequence);
        }
    }

    final TreeSet<Move> pending = new TreeSet<>();
    private final Stock initial;
    private double production;
    private double amount;
    private double hour;
    private double waste;
    private long shortages;
    private boolean shortOfStock;

    InventoryStore(Stock stock) {
        initial = stock;
        amount = stock.amount();
        production = stock.production();
    }

    Stock stock() {
        return new Stock(initial.location(), initial.resource(), amount, production,
                initial.consumption(), initial.reserve(), initial.capacity());
    }

    void setProduction(double rate) {
        production = rate;
        trackShortage();
    }

    void advance(double until) {
        double balance = balance(amount, until - hour);
        waste += Math.max(0, balance - initial.capacity());
        amount = clamp(balance);
        hour = until;
        trackShortage();
    }

    private void trackShortage() {
        boolean low = amount < initial.reserve() || (amount == 0 && production < initial.consumption());
        if (low && !shortOfStock) {
            shortages++;
        }
        shortOfStock = low;
    }

    double load(double requested) {
        double loaded = Math.min(requested, Math.max(0, amount - initial.reserve()));
        amount -= loaded;
        trackShortage();
        return loaded;
    }

    double receive(double cargo) {
        double accepted = Math.min(cargo, initial.capacity() - amount);
        amount += accepted;
        waste += cargo - accepted;
        trackShortage();
        return accepted;
    }

    String firstConflict(Set<String> ignored, Set<String> inTransit) {
        double currentAmount = amount;
        double currentHour = hour;
        for (Move move : pending) {
            if (ignored.contains(move.missionId())) {
                continue;
            }
            currentAmount = clamp(balance(currentAmount, move.hour() - currentHour)) + move.amount();
            if ((move.amount() < 0 && currentAmount < initial.reserve() - 1e-9)
                    || (currentAmount > initial.capacity() + 1e-9 && !inTransit.contains(move.missionId()))) {
                return move.missionId();
            }
            currentAmount = clamp(currentAmount);
            currentHour = move.hour();
        }
        return null;
    }

    double waste() {
        return waste;
    }

    long shortages() {
        return shortages;
    }

    private double balance(double stock, double hours) {
        return stock + hours / 24 * (production - initial.consumption());
    }

    private double clamp(double stock) {
        return Math.max(0, Math.min(initial.capacity(), stock));
    }
}
