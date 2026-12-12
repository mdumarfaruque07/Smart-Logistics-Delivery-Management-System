package logistics.inventory;

import java.util.HashMap;
import java.util.Map;

/** Available stock at one warehouse, keyed by product SKU. */
public final class Inventory {
    private final Map<String, Integer> stock = new HashMap<>();

    public synchronized int available(String sku) {
        validateSku(sku);
        return stock.getOrDefault(sku, 0);
    }

    public synchronized void restock(String sku, int quantity) {
        validateQuantity(quantity);
        stock.put(sku, Math.addExact(available(sku), quantity));
    }

    public synchronized boolean tryReserve(String sku, int quantity) {
        validateQuantity(quantity);
        int remaining = available(sku);
        if (remaining < quantity) {
            return false;
        }
        stock.put(sku, remaining - quantity);
        return true;
    }

    private static void validateSku(String sku) {
        if (sku == null || sku.isBlank()) {
            throw new IllegalArgumentException("A product SKU is required");
        }
    }

    private static void validateQuantity(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
    }
}
