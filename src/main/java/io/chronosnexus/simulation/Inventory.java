package io.chronosnexus.simulation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import io.chronosnexus.scheduling.Schedule.Assignment;
import io.chronosnexus.simulation.InventoryStore.Move;
import io.chronosnexus.supply.Stock;
import io.chronosnexus.supply.StockForecast;

final class Inventory {
    private final Map<Key, InventoryStore> stores = new LinkedHashMap<>();
    private final Map<String, Transfer> transfers = new HashMap<>();
    private final TreeSet<Move> pending = new TreeSet<>();
    private final Set<String> inTransit = new HashSet<>();
    private long sequence;
    private int deliveredMissions;
    private double delivered;
    private double lostCargo;

    Inventory(List<Stock> stocks) {
        for (Stock stock : stocks) {
            var key = new Key(stock.location(), stock.resource());
            if (stores.putIfAbsent(key, new InventoryStore(stock)) != null) {
                throw new IllegalArgumentException("Duplicate stock: " + key);
            }
        }
    }

    List<Double> pickupHours(Assignment plan) {
        var mission = plan.mission();
        var source = stores.get(new Key(mission.from(), mission.resource()));
        return source == null ? List.of() : source.pickupHours(mission.cargo(), plan.departure(), mission.deadline());
    }

    boolean canReserve(Assignment plan) {
        var transfer = transfer(plan);
        if (transfer == null) {
            return false;
        }
        var load = transfer.load;
        var arrival = transfer.arrival;
        load.store().pending.add(load);
        arrival.store().pending.add(arrival);
        boolean valid = load.store().firstConflict(Set.of(), inTransit) == null
                && (load.store() == arrival.store() || arrival.store().firstConflict(Set.of(), inTransit) == null);
        load.store().pending.remove(load);
        arrival.store().pending.remove(arrival);
        return valid;
    }

    void reserve(Assignment plan) {
        var transfer = transfer(plan);
        if (transfer == null || transfers.putIfAbsent(plan.mission().id(), transfer) != null) {
            throw new IllegalStateException("Duplicate or invalid cargo reservation: " + plan.mission().id());
        }
        sequence += 2;
        add(transfer.load);
        add(transfer.arrival);
    }

    private Transfer transfer(Assignment plan) {
        var mission = plan.mission();
        var source = stores.get(new Key(mission.from(), mission.resource()));
        var target = stores.get(new Key(mission.to(), mission.resource()));
        if (source == null || target == null || mission.cargo() <= 0
                || transfers.containsKey(mission.id())) {
            return null;
        }
        var load = new Move(mission.id(), plan.departure(), false, sequence, -mission.cargo(), source);
        var arrival = new Move(mission.id(), plan.arrival(), plan.arrival() > plan.departure(),
                sequence + 1, mission.cargo(), target);
        return new Transfer(load, arrival);
    }

    void release(String missionId) {
        var transfer = transfers.remove(missionId);
        inTransit.remove(missionId);
        if (transfer != null) {
            remove(transfer.load);
            remove(transfer.arrival);
            lostCargo += transfer.loaded;
        }
    }

    void advance(double hour, boolean inclusive) {
        advance(hour, inclusive, id -> { });
    }

    void advance(double hour, boolean inclusive, java.util.function.Consumer<String> onCompleted) {
        while (!pending.isEmpty()) {
            var move = pending.first();
            if (move.hour() > hour || (move.hour() == hour && !inclusive && !move.boundaryArrival())) {
                break;
            }
            remove(move);
            var transfer = transfers.get(move.missionId());
            move.store().advance(move.hour());
            if (move == transfer.load) {
                transfer.loaded = move.store().load(-move.amount());
                inTransit.add(move.missionId());
            } else {
                double accepted = move.store().receive(transfer.loaded);
                delivered += accepted;
                if (accepted > 0 && accepted >= move.amount() - 1e-9) {
                    deliveredMissions++;
                    onCompleted.accept(move.missionId());
                }
                transfers.remove(move.missionId());
                inTransit.remove(move.missionId());
            }
        }
        for (InventoryStore store : stores.values()) {
            store.advance(hour);
        }
    }

    void updateProduction(List<StockForecast> updates) {
        for (StockForecast forecast : updates) {
            var stock = forecast.stock();
            var store = stores.get(new Key(stock.location(), stock.resource()));
            if (store != null) {
                store.setProduction(stock.production());
            }
        }
    }

    Set<String> conflictingPlans(Set<String> removed) {
        var conflicts = new HashSet<>(removed);
        boolean changed;
        do {
            changed = false;
            for (InventoryStore store : stores.values()) {
                String conflict = store.firstConflict(conflicts, inTransit);
                changed |= conflict != null && conflicts.add(conflict);
            }
        } while (changed);
        return conflicts;
    }

    List<StockForecast> forecasts(String resource, double hour) {
        var forecasts = new ArrayList<StockForecast>();
        for (var entry : stores.entrySet()) {
            if (entry.getKey().resource().equals(resource)) {
                forecasts.add(forecast(entry.getValue(), hour));
            }
        }
        return forecasts;
    }

    SimulationResult.Cargo cargo() {
        double waste = lostCargo;
        long shortages = 0;
        var stocks = new ArrayList<Stock>();
        for (InventoryStore store : stores.values()) {
            waste += store.waste();
            shortages += store.shortages();
            stocks.add(store.stock());
        }
        return new SimulationResult.Cargo(deliveredMissions, delivered, waste, shortages, stocks);
    }

    private static StockForecast forecast(InventoryStore store, double hour) {
        var changes = new ArrayList<StockForecast.Change>();
        for (Move move : store.pending) {
            changes.add(new StockForecast.Change((move.hour() - hour) / 24, move.amount()));
        }
        return StockForecast.withChanges(store.stock(), changes);
    }

    private void add(Move move) {
        pending.add(move);
        move.store().pending.add(move);
    }

    private void remove(Move move) {
        pending.remove(move);
        move.store().pending.remove(move);
    }

    private record Key(String location, String resource) {
    }

    private static final class Transfer {
        final Move load;
        final Move arrival;
        double loaded;

        Transfer(Move load, Move arrival) {
            this.load = load;
            this.arrival = arrival;
        }
    }
}
