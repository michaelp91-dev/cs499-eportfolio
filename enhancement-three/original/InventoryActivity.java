package com.example.projectthree;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.util.List;

/**
 * Displays the signed-in user's inventory as a grid and performs create, read,
 * update, and delete operations against the persistent SQLite database.
 */
public class InventoryActivity extends AppCompatActivity implements InventoryAdapter.ItemActionListener {

    private InventoryDatabaseHelper databaseHelper;
    private InventoryAdapter adapter;
    private TextView tvEmpty;
    private long userId;
    private String username;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_inventory);
        WindowInsetHelper.apply(findViewById(R.id.main));

        userId = getIntent().getLongExtra(AppConstants.EXTRA_USER_ID, -1);
        username = getIntent().getStringExtra(AppConstants.EXTRA_USERNAME);
        if (userId == -1) {
            Toast.makeText(this, R.string.missing_session, Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }

        databaseHelper = new InventoryDatabaseHelper(this);
        tvEmpty = findViewById(R.id.tvEmpty);

        TextView tvGreeting = findViewById(R.id.tvGreeting);
        tvGreeting.setText(getString(R.string.inventory_greeting, username));

        RecyclerView recyclerView = findViewById(R.id.rvInventory);
        // A single-column GridLayoutManager still uses the grid API the assignment requires
        // and pairs with the header row to look like a data table.
        recyclerView.setLayoutManager(new GridLayoutManager(this, 1));
        adapter = new InventoryAdapter(this);
        recyclerView.setAdapter(adapter);

        FloatingActionButton fabAdd = findViewById(R.id.fabAdd);
        fabAdd.setOnClickListener(v -> showAddItemDialog());

        findViewById(R.id.btnLogout).setOnClickListener(v -> logout());

        loadInventory();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (databaseHelper != null) {
            loadInventory();
        }
    }

    /**
     * Reads every inventory row for this user and refreshes the grid.
     */
    private void loadInventory() {
        List<InventoryItem> items = databaseHelper.getItemsForUser(userId);
        adapter.setItems(items);
        tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /**
     * Create: inserts a new item name and quantity into the inventory table.
     */
    private void showAddItemDialog() {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_item, null);
        EditText etItemName = dialogView.findViewById(R.id.etItemName);
        EditText etQuantity = dialogView.findViewById(R.id.etQuantity);

        new AlertDialog.Builder(this)
                .setTitle(R.string.add_item_title)
                .setView(dialogView)
                .setPositiveButton(R.string.action_save, (dialog, which) -> {
                    String name = etItemName.getText().toString().trim();
                    Integer quantity = parseQuantity(etQuantity.getText().toString());
                    if (name.isEmpty() || quantity == null) {
                        Toast.makeText(this, R.string.error_empty_item, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    long itemId = databaseHelper.addItem(name, quantity, userId);
                    if (itemId != -1) {
                        Toast.makeText(this, R.string.item_added, Toast.LENGTH_SHORT).show();
                        loadInventory();
                        notifyIfLowStock(name, quantity);
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    @Override
    public void onIncreaseClicked(InventoryItem item) {
        updateQuantity(item, item.getQuantity() + 1);
    }

    @Override
    public void onDecreaseClicked(InventoryItem item) {
        if (item.getQuantity() <= 0) {
            return;
        }
        updateQuantity(item, item.getQuantity() - 1);
    }

    /**
     * Update: lets the user type a new quantity for one existing row.
     */
    @Override
    public void onQuantityClicked(InventoryItem item) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(item.getQuantity()));
        input.setSelection(input.getText().length());

        new AlertDialog.Builder(this)
                .setTitle(R.string.edit_quantity_title)
                .setView(input)
                .setPositiveButton(R.string.action_save, (dialog, which) -> {
                    Integer quantity = parseQuantity(input.getText().toString());
                    if (quantity == null) {
                        Toast.makeText(this, R.string.error_empty_item, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    updateQuantity(item, quantity);
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    /**
     * Delete: removes the selected row from the inventory table after confirmation.
     */
    @Override
    public void onDeleteClicked(InventoryItem item) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.confirm_delete_title)
                .setMessage(getString(R.string.confirm_delete_message, item.getName()))
                .setPositiveButton(R.string.action_delete, (dialog, which) -> {
                    if (databaseHelper.deleteItem(item.getId())) {
                        Toast.makeText(this, R.string.item_deleted, Toast.LENGTH_SHORT).show();
                        loadInventory();
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void updateQuantity(InventoryItem item, int newQuantity) {
        if (databaseHelper.updateItemQuantity(item.getId(), newQuantity)) {
            Toast.makeText(this, R.string.item_updated, Toast.LENGTH_SHORT).show();
            loadInventory();
            notifyIfLowStock(item.getName(), newQuantity);
        }
    }

    /**
     * Sends an SMS only when stock hits the trigger and the user granted permission.
     * A toast still appears so the rest of the app remains useful without SMS.
     */
    private void notifyIfLowStock(String itemName, int quantity) {
        if (quantity > AppConstants.LOW_STOCK_THRESHOLD) {
            return;
        }

        Toast.makeText(this, getString(R.string.low_stock_toast, itemName, quantity), Toast.LENGTH_LONG).show();

        if (!SmsNotificationHelper.hasSmsPermission(this)
                || !SmsNotificationHelper.isSmsEnabled(this, userId)) {
            return;
        }

        boolean sent = SmsNotificationHelper.sendLowStockAlert(this, userId, itemName, quantity);
        if (sent) {
            Toast.makeText(this, getString(R.string.sms_sent, itemName), Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, R.string.sms_send_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private Integer parseQuantity(String rawValue) {
        if (rawValue == null || rawValue.trim().isEmpty()) {
            return null;
        }
        try {
            int quantity = Integer.parseInt(rawValue.trim());
            return quantity < 0 ? null : quantity;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private void logout() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (databaseHelper != null) {
            databaseHelper.close();
        }
    }
}
