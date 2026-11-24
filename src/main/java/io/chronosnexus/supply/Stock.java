package io.chronosnexus.supply;

public record Stock(String location, String resource, double amount, double production,
        double consumption, double reserve, double capacity) {
    public Stock {
        if (location == null || location.isBlank() || resource == null || resource.isBlank()) {
            throw new IllegalArgumentException("Location and resource are required");
        }
        checkAmount(amount);
        checkAmount(production);
        checkAmount(consumption);
        checkAmount(reserve);
        checkAmount(capacity);
        if (amount > capacity || reserve > capacity) {
            throw new IllegalArgumentException("Stock and reserve must fit in storage");
        }
    }

    public double dailyChange() {
        return production - consumption;
    }

    Stock afterDispatch(double quantity) {
        return new Stock(location, resource, amount - quantity, production, consumption, reserve, capacity);
    }

    static void checkAmount(double value) {
        if (!Double.isFinite(value) || value < 0) {
            throw new IllegalArgumentException("Amounts and days must be finite and nonnegative");
        }
    }
}
