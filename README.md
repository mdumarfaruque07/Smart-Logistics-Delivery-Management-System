# Smart Logistics & Delivery Management System

This project models how a delivery platform accepts orders, reserves warehouse stock and assigns deliveries. The first working component tracks inventory for one warehouse in memory. Stock lasts for the lifetime of the Inventory instance.

## Run the inventory checks

From the project root with JDK 11 or newer installed, run the following commands.

```sh
javac -d out backend/src/main/java/logistics/inventory/Inventory.java backend/src/test/java/logistics/inventory/InventoryTest.java
java -cp out logistics.inventory.InventoryTest
```

The example adds three notebooks, reserves two and rejects a second request for two. Two callers then request the last notebook. The stock check and deduction share a lock on the warehouse inventory, so only one caller can reserve it.
