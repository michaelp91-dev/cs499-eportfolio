package com.example.projectthree;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Calls the inventory server. Users and inventory stay in MySQL on that machine.
 * This phone does not open a database and does not hold the database password.
 * After login the server gives back a session token. The token is sent on every
 * later call, and the server uses it, not a user id from the phone, to pick the account.
 */
public class InventoryDatabaseHelper {

    /** Returned when the server cannot be reached. A bad login is -1. */
    public static final long NO_SERVER = -2L;

    public static final int SAVED = 1;
    public static final int REJECTED = 0;

    /** The emulator reaches this computer at 10.0.2.2. */
    private static final String BASE_URL = "http://10.0.2.2:8080";

    private long userId = -1;
    private String sessionToken;
    private volatile boolean sessionExpired;

    public InventoryDatabaseHelper(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("context");
        }
    }

    public void close() {
        // Each call opens its own connection.
    }

    /**
     * @return the token from the last login, or null when nobody is signed in
     */
    public String getSessionToken() {
        return sessionToken;
    }

    /**
     * Continues a session that was started on the login screen.
     */
    public void useSession(long userId, String token) {
        this.userId = userId;
        this.sessionToken = token;
        this.sessionExpired = false;
    }

    /**
     * @return true after the server refused the token, so the user must log in again
     */
    public boolean isSessionExpired() {
        return sessionExpired;
    }

    /**
     * Tells the server to forget this token.
     */
    public void logout() {
        if (sessionToken != null) {
            post("/logout", "");
        }
        sessionToken = null;
        userId = -1;
    }

    /**
     * Keeps the token from the server for later calls.
     *
     * @return the user id when the pair matches, -1 when it does not, or NO_SERVER
     */
    public long authenticateUser(String username, String password) {
        Reply reply = post("/login", form("username", username, "password", password));
        if (reply == null) {
            return NO_SERVER;
        }
        if (reply.code != 200) {
            return -1;
        }
        String[] parts = reply.body.split("\t", -1);
        if (parts.length < 2 || parts[1].isEmpty()) {
            return -1;
        }
        long id = parseLong(parts[0]);
        if (id < 0) {
            return -1;
        }
        useSession(id, parts[1]);
        return id;
    }

    /**
     * @return the new user id, -1 when that username is already stored, or NO_SERVER
     */
    public long createUser(String username, String password) {
        Reply reply = post("/users", form("username", username, "password", password));
        if (reply == null) {
            return NO_SERVER;
        }
        if (reply.code == 200) {
            return parseLong(reply.body);
        }
        if (reply.code == 409) {
            return -1;
        }
        return NO_SERVER;
    }

    /**
     * @return the new item id, -1 when the server rejects the row, or NO_SERVER
     */
    public long addItem(String itemName, int quantity) {
        Reply reply = post("/items", form(
                "name", itemName,
                "quantity", Integer.toString(quantity)));
        if (reply == null) {
            return NO_SERVER;
        }
        if (reply.code == 200) {
            return parseLong(reply.body);
        }
        if (reply.code == 409 || reply.code == 400) {
            return -1;
        }
        return NO_SERVER;
    }

    /**
     * Asks the server to add delta to one item for this account.
     * The server rolls the change back when the row is missing or the result would be negative.
     */
    public int changeQuantity(long itemId, int delta) {
        Reply reply = post("/quantity", form(
                "itemId", Long.toString(itemId),
                "delta", Integer.toString(delta)));
        if (reply == null) {
            return (int) NO_SERVER;
        }
        if (reply.code == 200) {
            return SAVED;
        }
        if (reply.code == 409 || reply.code == 404) {
            return REJECTED;
        }
        return (int) NO_SERVER;
    }

    /**
     * Removes one item when it belongs to this account.
     */
    public int deleteItem(long itemId) {
        Reply reply = post("/delete", form(
                "itemId", Long.toString(itemId)));
        if (reply == null) {
            return (int) NO_SERVER;
        }
        if (reply.code == 200) {
            return SAVED;
        }
        if (reply.code == 404) {
            return REJECTED;
        }
        return (int) NO_SERVER;
    }

    /**
     * @return the rows for this account, or null when the server cannot be reached
     */
    public List<InventoryItem> getItemsForUser() {
        Reply reply = get("/items");
        if (reply == null || reply.code != 200) {
            return null;
        }
        return parseItems(reply.body);
    }

    /**
     * @return items at quantity zero for this account, or null when the server cannot be reached
     */
    public List<InventoryItem> lowStock() {
        Reply reply = get("/low-stock");
        if (reply == null || reply.code != 200) {
            return null;
        }
        List<InventoryItem> items = new ArrayList<>();
        if (reply.body.isEmpty()) {
            return items;
        }
        for (String line : reply.body.split("\n")) {
            if (line.isEmpty()) {
                continue;
            }
            String[] parts = line.split("\t", -1);
            if (parts.length < 2) {
                continue;
            }
            items.add(new InventoryItem(0L, parts[0], parseInt(parts[1]), userId));
        }
        return items;
    }

    private static List<InventoryItem> parseItems(String body) {
        List<InventoryItem> items = new ArrayList<>();
        if (body == null || body.isEmpty()) {
            return items;
        }
        for (String line : body.split("\n")) {
            if (line.isEmpty()) {
                continue;
            }
            String[] parts = line.split("\t", -1);
            if (parts.length < 4) {
                continue;
            }
            items.add(new InventoryItem(
                    parseLong(parts[0]),
                    parts[1],
                    parseInt(parts[2]),
                    parseLong(parts[3])));
        }
        return items;
    }

    private Reply post(String path, String form) {
        HttpURLConnection connection = null;
        try {
            connection = open(path);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            byte[] bytes = form.getBytes("UTF-8");
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(bytes);
            }
            return read(connection);
        } catch (IOException exception) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private Reply get(String path) {
        HttpURLConnection connection = null;
        try {
            connection = open(path);
            connection.setRequestMethod("GET");
            return read(connection);
        } catch (IOException exception) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private HttpURLConnection open(String path) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(BASE_URL + path).openConnection();
        connection.setConnectTimeout(4000);
        connection.setReadTimeout(4000);
        if (sessionToken != null) {
            connection.setRequestProperty("Authorization", "Bearer " + sessionToken);
        }
        return connection;
    }

    private Reply read(HttpURLConnection connection) throws IOException {
        int code = connection.getResponseCode();
        if (code == 401 && sessionToken != null) {
            sessionExpired = true;
        }
        InputStream stream = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
        String body = "";
        if (stream != null) {
            body = readStream(stream).trim();
        }
        return new Reply(code, body);
    }

    private static String form(String... pairs) {
        StringBuilder body = new StringBuilder();
        for (int index = 0; index < pairs.length; index += 2) {
            if (body.length() > 0) {
                body.append('&');
            }
            body.append(encode(pairs[index]));
            body.append('=');
            body.append(encode(pairs[index + 1]));
        }
        return body.toString();
    }

    private static String readStream(InputStream stream) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int count;
        try (InputStream input = stream) {
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
        }
        return new String(output.toByteArray(), "UTF-8");
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static long parseLong(String raw) {
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    private static int parseInt(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private static final class Reply {
        private final int code;
        private final String body;

        private Reply(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }
}
