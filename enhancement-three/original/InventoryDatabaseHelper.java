package com.example.projectthree;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Persistent SQLite helper for InventoryApp.
 *
 * users: stores login credentials. This table is never shown in the inventory grid.
 * inventory: stores item names and quantities displayed as a grid after login.
 *
 * The database file remains on the device after the app is closed, so user
 * accounts and inventory rows survive process death.
 */
public class InventoryDatabaseHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "inventory_app.db";
    // Version 2 adds the built-in test account and sample inventory rows.
    private static final int DATABASE_VERSION = 2;

    /** Preloaded login used for emulator and classroom testing. */
    public static final String TEST_USERNAME = "test";
    public static final String TEST_PASSWORD = "test";

    public static final String TABLE_USERS = "users";
    public static final String COL_USER_ID = "id";
    public static final String COL_USERNAME = "username";
    public static final String COL_PASSWORD = "password";

    public static final String TABLE_INVENTORY = "inventory";
    public static final String COL_ITEM_ID = "id";
    public static final String COL_ITEM_NAME = "item_name";
    public static final String COL_QUANTITY = "quantity";
    public static final String COL_ITEM_USER_ID = "user_id";

    public InventoryDatabaseHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        // Login data lives here and is only used during authentication.
        String createUsers = "CREATE TABLE " + TABLE_USERS + " ("
                + COL_USER_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + COL_USERNAME + " TEXT UNIQUE NOT NULL, "
                + COL_PASSWORD + " TEXT NOT NULL)";

        // Item rows shown in the inventory grid. user_id keeps each account separate.
        String createInventory = "CREATE TABLE " + TABLE_INVENTORY + " ("
                + COL_ITEM_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + COL_ITEM_NAME + " TEXT NOT NULL, "
                + COL_QUANTITY + " INTEGER NOT NULL, "
                + COL_ITEM_USER_ID + " INTEGER NOT NULL, "
                + "FOREIGN KEY(" + COL_ITEM_USER_ID + ") REFERENCES "
                + TABLE_USERS + "(" + COL_USER_ID + "))";

        db.execSQL(createUsers);
        db.execSQL(createInventory);
        seedTestData(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_INVENTORY);
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_USERS);
        onCreate(db);
    }

    @Override
    public void onOpen(SQLiteDatabase db) {
        super.onOpen(db);
        if (!db.isReadOnly()) {
            seedTestData(db);
        }
    }

    /**
     * Inserts a test user and a few warehouse items when they are not already present.
     * Login with username {@code test} and password {@code test}.
     */
    private void seedTestData(SQLiteDatabase db) {
        long userId = findUserId(db, TEST_USERNAME);
        if (userId == -1) {
            userId = insertUser(db, TEST_USERNAME, TEST_PASSWORD);
        }
        if (userId == -1 || countItemsForUser(db, userId) > 0) {
            return;
        }

        insertItem(db, "Wooden Pallets", 24, userId);
        insertItem(db, "Shipping Boxes", 0, userId);
        insertItem(db, "Packing Tape", 18, userId);
        insertItem(db, "Safety Gloves", 6, userId);
    }

    private long insertUser(SQLiteDatabase db, String username, String password) {
        ContentValues values = new ContentValues();
        values.put(COL_USERNAME, username);
        values.put(COL_PASSWORD, password);
        return db.insert(TABLE_USERS, null, values);
    }

    private long insertItem(SQLiteDatabase db, String itemName, int quantity, long userId) {
        ContentValues values = new ContentValues();
        values.put(COL_ITEM_NAME, itemName);
        values.put(COL_QUANTITY, quantity);
        values.put(COL_ITEM_USER_ID, userId);
        return db.insert(TABLE_INVENTORY, null, values);
    }

    private long findUserId(SQLiteDatabase db, String username) {
        Cursor cursor = db.query(
                TABLE_USERS,
                new String[]{COL_USER_ID},
                COL_USERNAME + " = ?",
                new String[]{username},
                null,
                null,
                null
        );
        long userId = -1;
        if (cursor.moveToFirst()) {
            userId = cursor.getLong(cursor.getColumnIndexOrThrow(COL_USER_ID));
        }
        cursor.close();
        return userId;
    }

    private int countItemsForUser(SQLiteDatabase db, long userId) {
        Cursor cursor = db.query(
                TABLE_INVENTORY,
                new String[]{COL_ITEM_ID},
                COL_ITEM_USER_ID + " = ?",
                new String[]{String.valueOf(userId)},
                null,
                null,
                null
        );
        int count = cursor.getCount();
        cursor.close();
        return count;
    }

    /**
     * Inserts a new username and password. Returns false if the username already exists.
     */
    public boolean createUser(String username, String password) {
        if (usernameExists(username)) {
            return false;
        }

        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COL_USERNAME, username);
        values.put(COL_PASSWORD, password);
        long rowId = db.insert(TABLE_USERS, null, values);
        return rowId != -1;
    }

    public boolean usernameExists(String username) {
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(
                TABLE_USERS,
                new String[]{COL_USER_ID},
                COL_USERNAME + " = ?",
                new String[]{username},
                null,
                null,
                null
        );
        boolean exists = cursor.moveToFirst();
        cursor.close();
        return exists;
    }

    /**
     * Checks the typed username and password against the users table.
     *
     * @return the user id when the pair matches, or -1 when login fails
     */
    public long authenticateUser(String username, String password) {
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(
                TABLE_USERS,
                new String[]{COL_USER_ID},
                COL_USERNAME + " = ? AND " + COL_PASSWORD + " = ?",
                new String[]{username, password},
                null,
                null,
                null
        );

        long userId = -1;
        if (cursor.moveToFirst()) {
            userId = cursor.getLong(cursor.getColumnIndexOrThrow(COL_USER_ID));
        }
        cursor.close();
        return userId;
    }

    public long addItem(String itemName, int quantity, long userId) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COL_ITEM_NAME, itemName);
        values.put(COL_QUANTITY, quantity);
        values.put(COL_ITEM_USER_ID, userId);
        return db.insert(TABLE_INVENTORY, null, values);
    }

    public boolean updateItemQuantity(long itemId, int quantity) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COL_QUANTITY, quantity);
        int rows = db.update(
                TABLE_INVENTORY,
                values,
                COL_ITEM_ID + " = ?",
                new String[]{String.valueOf(itemId)}
        );
        return rows > 0;
    }

    public boolean deleteItem(long itemId) {
        SQLiteDatabase db = getWritableDatabase();
        int rows = db.delete(
                TABLE_INVENTORY,
                COL_ITEM_ID + " = ?",
                new String[]{String.valueOf(itemId)}
        );
        return rows > 0;
    }

    /**
     * Reads every inventory row for the signed-in user so the grid can be rebuilt.
     */
    public List<InventoryItem> getItemsForUser(long userId) {
        List<InventoryItem> items = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(
                TABLE_INVENTORY,
                new String[]{COL_ITEM_ID, COL_ITEM_NAME, COL_QUANTITY, COL_ITEM_USER_ID},
                COL_ITEM_USER_ID + " = ?",
                new String[]{String.valueOf(userId)},
                null,
                null,
                COL_ITEM_NAME + " COLLATE NOCASE ASC"
        );

        while (cursor.moveToNext()) {
            items.add(new InventoryItem(
                    cursor.getLong(cursor.getColumnIndexOrThrow(COL_ITEM_ID)),
                    cursor.getString(cursor.getColumnIndexOrThrow(COL_ITEM_NAME)),
                    cursor.getInt(cursor.getColumnIndexOrThrow(COL_QUANTITY)),
                    cursor.getLong(cursor.getColumnIndexOrThrow(COL_ITEM_USER_ID))
            ));
        }
        cursor.close();
        return items;
    }
}
