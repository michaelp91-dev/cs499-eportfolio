package com.example.projectthree;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;


/**
 * Login screen. Existing users are checked against the users table.
 * First-time users can create a username and password that is saved in SQLite.
 */
public class MainActivity extends AppCompatActivity {

    private EditText etUsername;
    private EditText etPassword;
    private InventoryDatabaseHelper databaseHelper;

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
     * Reads the form, looks up the pair in the users table, and opens the SMS screen.
     */
    private void attemptLogin() {
        String username = getUsernameInput();
        String password = getPasswordInput();
        if (username.isEmpty() || password.isEmpty()) {
            toast(R.string.error_empty_credentials);
            return;
        }

        long userId = databaseHelper.authenticateUser(username, password);
        if (userId == -1) {
            toast(R.string.error_invalid_credentials);
            return;
        }

        openPermissionScreen(userId, username);
    }

    /**
     * Saves a new login when the username is not already in the database.
     */
    private void createAccount() {
        String username = getUsernameInput();
        String password = getPasswordInput();
        if (username.isEmpty() || password.isEmpty()) {
            toast(R.string.error_empty_credentials);
            return;
        }

        if (databaseHelper.usernameExists(username)) {
            toast(R.string.error_username_taken);
            return;
        }

        boolean created = databaseHelper.createUser(username, password);
        if (created) {
            toast(R.string.account_created);
            etPassword.setText("");
        } else {
            toast(R.string.account_create_failed);
        }
    }

    private void openPermissionScreen(long userId, String username) {
        Intent intent = new Intent(this, PermissionActivity.class);
        intent.putExtra(AppConstants.EXTRA_USER_ID, userId);
        intent.putExtra(AppConstants.EXTRA_USERNAME, username);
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
        if (databaseHelper != null) {
            databaseHelper.close();
        }
    }
}
