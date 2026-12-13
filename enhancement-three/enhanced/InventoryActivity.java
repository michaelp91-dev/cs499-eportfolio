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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Displays the signed-in user's inventory as a grid.
 * Quantity changes go to the server. The server keeps the SQL.
 */
public class InventoryActivity extends AppCompatActivity implements InventoryAdapter.ItemActionListener {

    private InventoryDatabaseHelper databaseHelper;
    private InventoryAdapter adapter;
    private TextView tvEmpty;
    private long userId;
    private String username;
    private String sessionToken;
    private final ExecutorService requests = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_inventory);
        WindowInsetHelper.apply(findViewById(R.id.main));

        userId = getIntent().getLongExtra(AppConstants.EXTRA_USER_ID, -1);
        username = getIntent().getStringExtra(AppConstants.EXTRA_USERNAME);
        sessionToken = getIntent().getStringExtra(AppConstants.EXTRA_SESSION_TOKEN);
        if (userId == -1 || sessionToken == null) {
            Toast.makeText(this, R.string.missing_session, Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }

        databaseHelper = new InventoryDatabaseHelper(this);
        databaseHelper.useSession(userId, sessionToken);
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
     * Reads this account's rows from the server and refreshes the grid.
     */
    private void loadInventory() {
        requests.execute(() -> {
            List<InventoryItem> items = databaseHelper.getItemsForUser();
            runOnUiThread(() -> showItems(items));
        });
    }

    private void showItems(List<InventoryItem> items) {
        if (isFinishing()) {
            return;
        }
        if (items == null) {
            if (!endSessionIfExpired()) {
                Toast.makeText(this, R.string.error_no_server, Toast.LENGTH_SHORT).show();
            }
            return;
        }
        adapter.setItems(items);
        tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /**
     * Create: asks the server to store a new item name and quantity.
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
                    requests.execute(() -> {
                        long itemId = databaseHelper.addItem(name, quantity);
                        runOnUiThread(() -> finishAdd(name, itemId));
                    });
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void finishAdd(String name, long itemId) {
        if (isFinishing()) {
            return;
        }
        if (endSessionIfExpired()) {
            return;
        }
        if (itemId == InventoryDatabaseHelper.NO_SERVER) {
            Toast.makeText(this, R.string.error_no_server, Toast.LENGTH_SHORT).show();
            return;
        }
        if (itemId == -1) {
            Toast.makeText(this, R.string.error_empty_item, Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, R.string.item_added, Toast.LENGTH_SHORT).show();
        refreshAndReportLowStock(name);
    }

    @Override
    public void onIncreaseClicked(InventoryItem item) {
        updateByDelta(item, 1);
    }

    @Override
    public void onDecreaseClicked(InventoryItem item) {
        updateByDelta(item, -1);
    }

    /**
     * Update: the typed quantity is sent as the difference from the quantity on screen.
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
                    updateByDelta(item, quantity - item.getQuantity());
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    /**
     * Delete: asks the server to remove this account's row.
     */
    @Override
    public void onDeleteClicked(InventoryItem item) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.confirm_delete_title)
                .setMessage(getString(R.string.confirm_delete_message, item.getName()))
                .setPositiveButton(R.string.action_delete, (dialog, which) -> requests.execute(() -> {
                    int result = databaseHelper.deleteItem(item.getId());
                    runOnUiThread(() -> finishDelete(result));
                }))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void finishDelete(int result) {
        if (isFinishing()) {
            return;
        }
        if (endSessionIfExpired()) {
            return;
        }
        if (result == (int) InventoryDatabaseHelper.NO_SERVER) {
            Toast.makeText(this, R.string.error_no_server, Toast.LENGTH_SHORT).show();
            return;
        }
        if (result != InventoryDatabaseHelper.SAVED) {
            loadInventory();
            return;
        }
        Toast.makeText(this, R.string.item_deleted, Toast.LENGTH_SHORT).show();
        loadInventory();
    }

    private void updateByDelta(InventoryItem item, int delta) {
        requests.execute(() -> {
            int result = databaseHelper.changeQuantity(item.getId(), delta);
            runOnUiThread(() -> finishQuantity(item.getName(), result));
        });
    }

    private void finishQuantity(String itemName, int result) {
        if (isFinishing()) {
            return;
        }
        if (endSessionIfExpired()) {
            return;
        }
        if (result == (int) InventoryDatabaseHelper.NO_SERVER) {
            Toast.makeText(this, R.string.error_no_server, Toast.LENGTH_SHORT).show();
            return;
        }
        if (result != InventoryDatabaseHelper.SAVED) {
            Toast.makeText(this, R.string.quantity_rejected, Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, R.string.item_updated, Toast.LENGTH_SHORT).show();
        refreshAndReportLowStock(itemName);
    }

    /**
     * Reloads the grid, then toasts when the server still lists this item at zero.
     */
    private void refreshAndReportLowStock(String itemName) {
        requests.execute(() -> {
            List<InventoryItem> items = databaseHelper.getItemsForUser();
            List<InventoryItem> zeros = databaseHelper.lowStock();
            runOnUiThread(() -> {
                showItems(items);
                if (zeros == null) {
                    return;
                }
                for (InventoryItem zero : zeros) {
                    if (itemName.equals(zero.getName())) {
                        notifyIfLowStock(zero.getName(), zero.getQuantity());
                        break;
                    }
                }
            });
        });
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

    /**
     * When the server no longer accepts the token, goes back to the login screen.
     *
     * @return true when the session is over
     */
    private boolean endSessionIfExpired() {
        if (!databaseHelper.isSessionExpired()) {
            return false;
        }
        Toast.makeText(this, R.string.missing_session, Toast.LENGTH_SHORT).show();
        returnToLogin();
        return true;
    }

    private void logout() {
        // The server forgets the token. This runs on its own thread because onDestroy stops the request thread.
        InventoryDatabaseHelper helper = databaseHelper;
        new Thread(helper::logout).start();
        returnToLogin();
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        requests.shutdownNow();
        if (databaseHelper != null) {
            databaseHelper.close();
        }
    }
}
