package com.example.projectthree;

import android.Manifest;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;


/**
 * Asks the user whether InventoryApp may send SMS low-stock alerts.
 * Granting or denying this permission does not block access to inventory.
 */
public class PermissionActivity extends AppCompatActivity {

    private EditText etPhoneNumber;
    private long userId;
    private String username;
    private String sessionToken;

    private final ActivityResultLauncher<String> smsPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    String phoneNumber = getPhoneInput();
                    SmsNotificationHelper.saveAlertPhone(this, userId, phoneNumber);
                    SmsNotificationHelper.setSmsEnabled(this, userId, true);
                    toast(R.string.sms_permission_granted);
                } else {
                    // The user refused SMS. Inventory create/read/update/delete still works.
                    SmsNotificationHelper.setSmsEnabled(this, userId, false);
                    toast(R.string.sms_permission_denied);
                }
                openInventoryScreen();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_permission);
        WindowInsetHelper.apply(findViewById(R.id.main));

        userId = getIntent().getLongExtra(AppConstants.EXTRA_USER_ID, -1);
        username = getIntent().getStringExtra(AppConstants.EXTRA_USERNAME);
        sessionToken = getIntent().getStringExtra(AppConstants.EXTRA_SESSION_TOKEN);
        if (userId == -1 || sessionToken == null) {
            toast(R.string.missing_session);
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }

        etPhoneNumber = findViewById(R.id.etPhoneNumber);
        etPhoneNumber.setText(SmsNotificationHelper.getAlertPhone(this, userId));

        Button btnRequestSms = findViewById(R.id.btnRequestSms);
        Button btnSkipSms = findViewById(R.id.btnSkipSms);

        btnRequestSms.setOnClickListener(v -> requestSmsPermission());
        btnSkipSms.setOnClickListener(v -> skipSmsPermission());
    }

    /**
     * Requests SEND_SMS. A phone number is required so there is a destination for alerts.
     */
    private void requestSmsPermission() {
        if (getPhoneInput().isEmpty()) {
            toast(R.string.sms_phone_missing);
            return;
        }
        smsPermissionLauncher.launch(Manifest.permission.SEND_SMS);
    }

    /**
     * Continues into the inventory grid without enabling text alerts.
     */
    private void skipSmsPermission() {
        SmsNotificationHelper.setSmsEnabled(this, userId, false);
        toast(R.string.sms_skipped);
        openInventoryScreen();
    }

    private void openInventoryScreen() {
        Intent intent = new Intent(this, InventoryActivity.class);
        intent.putExtra(AppConstants.EXTRA_USER_ID, userId);
        intent.putExtra(AppConstants.EXTRA_USERNAME, username);
        intent.putExtra(AppConstants.EXTRA_SESSION_TOKEN, sessionToken);
        startActivity(intent);
        finish();
    }

    private String getPhoneInput() {
        return etPhoneNumber.getText().toString().trim();
    }

    private void toast(int messageRes) {
        Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show();
    }
}
