package com.example.projectthree;

/**
 * Shared extra keys used when moving between login, permission, and inventory screens.
 */
public final class AppConstants {

    public static final String EXTRA_USER_ID = "extra_user_id";
    public static final String EXTRA_USERNAME = "extra_username";
    public static final String EXTRA_SESSION_TOKEN = "extra_session_token";

    /** Quantity at or below this value is treated as a low-stock trigger. */
    public static final int LOW_STOCK_THRESHOLD = 0;

    private AppConstants() {
        // Utility class. No instances.
    }
}
