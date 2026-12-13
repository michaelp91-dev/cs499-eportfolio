package com.example.projectthree;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Login screen. The username and password are checked on the inventory server.
 * A new account is saved there too. The database password stays on that machine.
 */
public class MainActivity extends AppCompatActivity {

    private EditText etUsername;
    private EditText etPassword;
    private InventoryDatabaseHelper databaseHelper;
    private final ExecutorService requests = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        WindowInsetHelper.apply(findViewById(R.id.main));

        databaseHelper = new InventoryDatabaseHelper(this);
        etUsername = findViewById(R.id.etUsername);
        etPassword = findViewById(R.id.etPassword);
        Button btnLogin = findViewById(R.id.btnLogin);
        Button btnCreateAccount = findViewById(R.id.btnCreateAccount);

        btnLogin.setOnClickListener(v -> attemptLogin());
        btnCreateAccount.setOnClickListener(v -> createAccount());
    }

    /**
     * Reads the form and asks the server if the pair matches.
     */
    private void attemptLogin() {
        String username = getUsernameInput();
        String password = getPasswordInput();
        if (username.isEmpty() || password.isEmpty()) {
            toast(R.string.error_empty_credentials);
            return;
        }

        requests.execute(() -> {
            long userId = databaseHelper.authenticateUser(username, password);
            String token = databaseHelper.getSessionToken();
            runOnUiThread(() -> finishLogin(userId, username, token));
        });
    }

    private void finishLogin(long userId, String username, String token) {
        if (isFinishing()) {
            return;
        }
        if (userId == InventoryDatabaseHelper.NO_SERVER) {
            toast(R.string.error_no_server);
            return;
        }
        if (userId == -1) {
            toast(R.string.error_invalid_credentials);
            return;
        }
        openPermissionScreen(userId, username, token);
    }

    /**
     * Asks the server to store a new login. The server rejects a username that is already stored.
     */
    private void createAccount() {
        String username = getUsernameInput();
        String password = getPasswordInput();
        if (username.isEmpty() || password.isEmpty()) {
            toast(R.string.error_empty_credentials);
            return;
        }

        requests.execute(() -> {
            long userId = databaseHelper.createUser(username, password);
            runOnUiThread(() -> finishCreate(userId));
        });
    }

    private void finishCreate(long userId) {
        if (isFinishing()) {
            return;
        }
        if (userId == InventoryDatabaseHelper.NO_SERVER) {
            toast(R.string.error_no_server);
            return;
        }
        if (userId == -1) {
            toast(R.string.error_username_taken);
            return;
        }
        toast(R.string.account_created);
        etPassword.setText("");
    }

    private void openPermissionScreen(long userId, String username, String token) {
        Intent intent = new Intent(this, PermissionActivity.class);
        intent.putExtra(AppConstants.EXTRA_USER_ID, userId);
        intent.putExtra(AppConstants.EXTRA_USERNAME, username);
        intent.putExtra(AppConstants.EXTRA_SESSION_TOKEN, token);
        startActivity(intent);
        finish();
    }

    private String getUsernameInput() {
        return etUsername.getText().toString().trim();
    }

    private String getPasswordInput() {
        return etPassword.getText().toString();
    }

    private void toast(int messageRes) {
        Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show();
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
