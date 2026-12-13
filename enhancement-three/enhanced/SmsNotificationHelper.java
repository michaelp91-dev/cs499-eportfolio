package com.example.projectthree;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.telephony.SmsManager;

import androidx.core.content.ContextCompat;

/**
 * Sends low-stock SMS alerts when the user has granted SEND_SMS.
 * If permission is missing, the phone number is blank, or sending fails,
 * the rest of the app continues to work.
 */
public class SmsNotificationHelper {

    private static final String PREFS_NAME = "inventory_sms_prefs";
    private static final String KEY_PHONE_PREFIX = "alert_phone_";
    private static final String KEY_SMS_ENABLED_PREFIX = "sms_enabled_";

    private SmsNotificationHelper() {
        // Utility class. No instances.
    }

    public static boolean hasSmsPermission(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static void saveAlertPhone(Context context, long userId, String phoneNumber) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_PHONE_PREFIX + userId, phoneNumber).apply();
    }

    public static String getAlertPhone(Context context, long userId) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_PHONE_PREFIX + userId, "");
    }

    public static void setSmsEnabled(Context context, long userId, boolean enabled) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_SMS_ENABLED_PREFIX + userId, enabled).apply();
    }

    public static boolean isSmsEnabled(Context context, long userId) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_SMS_ENABLED_PREFIX + userId, false);
    }

    /**
     * Attempts to text the user about a low-stock item.
     *
     * @return true when SmsManager accepted the message
     */
    public static boolean sendLowStockAlert(Context context, long userId, String itemName, int quantity) {
        if (!hasSmsPermission(context) || !isSmsEnabled(context, userId)) {
            return false;
        }

        String phoneNumber = getAlertPhone(context, userId);
        if (phoneNumber == null || phoneNumber.trim().isEmpty()) {
            return false;
        }

        String message = "InventoryApp alert: " + itemName
                + " is low on stock. Current quantity: " + quantity + ".";

        try {
            SmsManager smsManager = getSmsManager(context);
            smsManager.sendTextMessage(phoneNumber.trim(), null, message, null, null);
            return true;
        } catch (Exception exception) {
            // Sending can fail on tablets, emulators without a radio, or after a later revoke.
            // Inventory create/update/delete must still succeed.
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private static SmsManager getSmsManager(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return context.getSystemService(SmsManager.class);
        }
        return SmsManager.getDefault();
    }
}
