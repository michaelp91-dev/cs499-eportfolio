import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The phone calls this process. The MySQL password stays in the environment
 * on this machine. It is not sent to the phone.
 *
 * Login returns a session token. Every other call must send it as
 * "Authorization: Bearer <token>". The server finds the account from that
 * token and ignores any account the phone claims. A request that names a
 * different userId is refused with 403.
 */
public final class InventoryServer {

    private static final Duration SESSION_LIFETIME = Duration.ofHours(8);

    private final InventoryStore store;
    private final SessionTokens sessions;
    private final HttpServer http;

    public InventoryServer(InventoryStore store, int port) throws IOException {
        this(store, port, new SessionTokens(SESSION_LIFETIME));
    }

    public InventoryServer(InventoryStore store, int port, SessionTokens sessions) throws IOException {
        this.store = store;
        this.sessions = sessions;
        this.http = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        this.http.createContext("/", this::handle);
    }

    public static void main(String[] args) throws Exception {
        InventoryStore store = InventoryStore.connectFromEnvironment();
        store.ensureSchema();
        int port = Integer.parseInt(valueOrDefault("INVENTORY_SERVER_PORT", "8080"));
        InventoryServer server = new InventoryServer(store, port);
        server.start();
        System.out.println("Inventory server is listening on " + server.port());
    }

    public void start() {
        http.start();
    }

    public void stop() {
        http.stop(0);
    }

    public int port() {
        return http.getAddress().getPort();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        try {
            if ("POST".equals(method) && "/login".equals(path)) {
                login(exchange);
            } else if ("POST".equals(method) && "/users".equals(path)) {
                createUser(exchange);
            } else if ("GET".equals(method) && "/items".equals(path)) {
                listItems(exchange);
            } else if ("POST".equals(method) && "/logout".equals(path)) {
                logout(exchange);
            } else if ("POST".equals(method) && "/items".equals(path)) {
                addItem(exchange);
            } else if ("POST".equals(method) && "/quantity".equals(path)) {
                changeQuantity(exchange);
            } else if ("POST".equals(method) && "/delete".equals(path)) {
                deleteItem(exchange);
            } else if ("GET".equals(method) && "/low-stock".equals(path)) {
                lowStock(exchange);
            } else {
                send(exchange, 404, "missing");
            }
        } catch (SQLException exception) {
            send(exchange, 500, "database");
        }
    }

    private void login(HttpExchange exchange) throws IOException, SQLException {
        Map<String, String> form = readForm(exchange);
        long userId = store.authenticateUser(form.get("username"), form.get("password"));
        if (userId == -1) {
            send(exchange, 401, "rejected");
            return;
        }
        send(exchange, 200, userId + "\t" + sessions.issue(userId));
    }

    private void logout(HttpExchange exchange) throws IOException {
        sessions.revoke(bearerToken(exchange));
        send(exchange, 200, "ok");
    }

    private void createUser(HttpExchange exchange) throws IOException, SQLException {
        Map<String, String> form = readForm(exchange);
        long userId = store.createUser(form.get("username"), form.get("password"));
        if (userId == -1) {
            send(exchange, 409, "rejected");
            return;
        }
        send(exchange, 200, Long.toString(userId));
    }

    private void listItems(HttpExchange exchange) throws IOException, SQLException {
        long userId = signedInUser(exchange, queryFields(exchange));
        if (userId == -1) {
            return;
        }
        send(exchange, 200, itemsText(store.getItemsForUser(userId)));
    }

    private void addItem(HttpExchange exchange) throws IOException, SQLException {
        Map<String, String> form = readForm(exchange);
        long userId = signedInUser(exchange, form);
        if (userId == -1) {
            return;
        }
        int quantity = parseInt(form.get("quantity"));
        if (quantity < 0) {
            send(exchange, 400, "rejected");
            return;
        }
        long itemId = store.addItem(form.get("name"), quantity, userId);
        if (itemId == -1) {
            send(exchange, 409, "rejected");
            return;
        }
        send(exchange, 200, Long.toString(itemId));
    }

    private void changeQuantity(HttpExchange exchange) throws IOException, SQLException {
        Map<String, String> form = readForm(exchange);
        long userId = signedInUser(exchange, form);
        if (userId == -1) {
            return;
        }
        long itemId = parseLong(form.get("itemId"));
        int delta = parseInt(form.get("delta"));
        if (itemId < 0 || delta == Integer.MIN_VALUE) {
            send(exchange, 400, "rejected");
            return;
        }
        // An item that is missing or belongs to another account looks the same: 404.
        if (store.findItem(userId, itemId) == null) {
            send(exchange, 404, "missing");
            return;
        }
        boolean saved = store.changeQuantity(userId, itemId, delta);
        send(exchange, saved ? 200 : 409, saved ? "ok" : "rejected");
    }

    private void deleteItem(HttpExchange exchange) throws IOException, SQLException {
        Map<String, String> form = readForm(exchange);
        long userId = signedInUser(exchange, form);
        if (userId == -1) {
            return;
        }
        long itemId = parseLong(form.get("itemId"));
        if (itemId < 0) {
            send(exchange, 400, "rejected");
            return;
        }
        boolean removed = store.deleteItem(userId, itemId);
        send(exchange, removed ? 200 : 404, removed ? "ok" : "missing");
    }

    private void lowStock(HttpExchange exchange) throws IOException, SQLException {
        long userId = signedInUser(exchange, queryFields(exchange));
        if (userId == -1) {
            return;
        }
        StringBuilder body = new StringBuilder();
        for (InventoryStore.Item item : store.lowStock(userId)) {
            body.append(clean(item.name)).append('\t').append(item.quantity).append('\n');
        }
        send(exchange, 200, body.toString());
    }

    /**
     * Finds the account from the session token. This is the only place a
     * protected call learns who is asking.
     * Sends 401 when the token is missing or not valid. Sends 403 when the
     * request also names a different userId.
     *
     * @return the signed-in user id, or -1 after a 401 or 403 has been sent
     */
    private long signedInUser(HttpExchange exchange, Map<String, String> fields) throws IOException {
        long userId = sessions.userIdFor(bearerToken(exchange));
        if (userId == -1) {
            exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
            send(exchange, 401, "unauthorized");
            return -1;
        }
        String claimed = fields.get("userId");
        if (claimed != null && parseLong(claimed) != userId) {
            send(exchange, 403, "forbidden");
            return -1;
        }
        return userId;
    }

    private static String bearerToken(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        return header.substring(7).trim();
    }

    private static Map<String, String> queryFields(HttpExchange exchange) {
        String query = exchange.getRequestURI().getRawQuery();
        return decode(query == null ? "" : query);
    }

    private static String itemsText(List<InventoryStore.Item> items) {
        StringBuilder body = new StringBuilder();
        for (InventoryStore.Item item : items) {
            body.append(item.id).append('\t')
                    .append(clean(item.name)).append('\t')
                    .append(item.quantity).append('\t')
                    .append(item.userId).append('\n');
        }
        return body.toString();
    }

    private static String clean(String name) {
        return name.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    private static Map<String, String> readForm(HttpExchange exchange) throws IOException {
        byte[] bytes;
        try (InputStream input = exchange.getRequestBody()) {
            bytes = input.readNBytes(8192);
        }
        return decode(new String(bytes, StandardCharsets.UTF_8));
    }

    static Map<String, String> decode(String raw) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) {
            return fields;
        }
        for (String pair : raw.split("&")) {
            int mark = pair.indexOf('=');
            if (mark < 0) {
                continue;
            }
            String key = urlDecode(pair.substring(0, mark));
            String value = urlDecode(pair.substring(mark + 1));
            fields.put(key, value);
        }
        return fields;
    }

    private static String urlDecode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static long parseLong(String raw) {
        if (raw == null || raw.isEmpty()) {
            return -1;
        }
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    private static int parseInt(String raw) {
        if (raw == null || raw.isEmpty()) {
            return Integer.MIN_VALUE;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException exception) {
            return Integer.MIN_VALUE;
        }
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static String valueOrDefault(String name, String fallback) {
        String value = System.getenv(name);
        if (value == null || value.isEmpty()) {
            return fallback;
        }
        return value;
    }
}
