package io.chronosnexus.supply;

public record ReservedDelivery(double arrivalDay, double amount) {
    public ReservedDelivery {
        Stock.checkAmount(arrivalDay);
        Stock.checkAmount(amount);
        if (amount == 0) {
            throw new IllegalArgumentException("A delivery must carry a positive amount");
        }
    }
}
