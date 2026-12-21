package logistics.order;

import logistics.inventory.Cart;

import java.util.List;

record Checkout(String deliveryAddress, List<Cart.Item> items, String destinationNode, Priority priority) {
    enum Priority { STANDARD, EXPRESS }

    Checkout {
        if (priority == null) {
            priority = Priority.STANDARD;
        }
    }
}
