package io.chronosnexus.supply;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StockForecastTest {
    @Test
    void forecastsTheProfessorExample() {
        var food = new Stock("A", "food", 10_000, 300, 700, 0, 12_000);
        var forecast = new StockForecast(food, List.of());

        assertEquals(25, forecast.shortageDay().orElseThrow());
        assertEquals(0, forecast.amountAt(26));
    }

    @Test
    void reservedDeliveryAtReserveThresholdPostponesShortage() {
        var food = new Stock("A", "food", 100, 0, 10, 20, 100);
        var forecast = new StockForecast(food, List.of(new ReservedDelivery(8, 40)));

        assertEquals(60, forecast.amountAt(8));
        assertEquals(12, forecast.shortageDay().orElseThrow());
    }

    @Test
    void capsStockAndStillReportsShortagesBeforeLateDeliveries() {
        var food = new Stock("A", "food", 20, 0, 10, 0, 100);
        var forecast = new StockForecast(food, List.of(new ReservedDelivery(5, 150)));

        assertEquals(2, forecast.shortageDay().orElseThrow());
        assertEquals(100, forecast.amountAt(5));
        var growing = new Stock("B", "food", 20, 15, 10, 10, 100);
        assertTrue(new StockForecast(growing, List.of()).shortageDay().isEmpty());
    }
}
