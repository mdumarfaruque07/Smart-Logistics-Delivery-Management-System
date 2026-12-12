package logistics.inventory;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;

public final class InventoryTest {
    public static void main(String[] args) throws Exception {
        Inventory inventory = new Inventory();
        String sku = "NOTEBOOK";
        inventory.restock(sku, 3);
        check(inventory.tryReserve(sku, 2), "Two notebooks should be available");
        check(!inventory.tryReserve(sku, 2), "Only one notebook remains");
        check(inventory.available(sku) == 1, "A rejected reservation must preserve stock");

        CountDownLatch start = new CountDownLatch(1);
        Callable<Boolean> reserveLastUnit = () -> {
            start.await();
            return inventory.tryReserve(sku, 1);
        };
        FutureTask<Boolean> first = new FutureTask<>(reserveLastUnit);
        FutureTask<Boolean> second = new FutureTask<>(reserveLastUnit);
        new Thread(first).start();
        new Thread(second).start();
        start.countDown();
        boolean firstReserved = first.get();
        boolean secondReserved = second.get();
        check(firstReserved != secondReserved, "Exactly one reservation should succeed");
        check(inventory.available(sku) == 0, "The last notebook should be reserved");
        System.out.println("Inventory checks passed.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
