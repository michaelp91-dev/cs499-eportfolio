package com.example.projectthree;

/**
 * One row from the inventory table. This model is shown in the on-screen grid
 * and is written back to SQLite when the user creates, updates, or deletes an item.
 */
public class InventoryItem {

    private final long id;
    private final String name;
    private final int quantity;
    private final long userId;

    public InventoryItem(long id, String name, int quantity, long userId) {
        this.id = id;
        this.name = name;
        this.quantity = quantity;
        this.userId = userId;
    }

    public long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getQuantity() {
        return quantity;
    }

    public long getUserId() {
        return userId;
    }

    public boolean isLowStock() {
        return quantity <= AppConstants.LOW_STOCK_THRESHOLD;
    }
}
