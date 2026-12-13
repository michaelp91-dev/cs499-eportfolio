import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryStoreTest {

    private static InventoryStore store;

    @BeforeAll
    static void openStore() throws Exception {
        String password = System.getenv("INVENTORY_DB_PASSWORD");
        String host = env("INVENTORY_DB_HOST", "127.0.0.1");
        String port = env("INVENTORY_DB_PORT", "3306");
        String name = env("INVENTORY_DB_NAME", "inventory");
        String user = env("INVENTORY_DB_USER", "inventory");
        String url = "jdbc:mysql://" + host + ":" + port + "/" + name
                + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=UTF-8";
        store = new InventoryStore(url, user, password);
        store.ensureSchema();
    }

    @BeforeEach
    void emptyTables() throws Exception {
        store.clearAll();
    }

    @AfterEach
    void emptyAgain() throws Exception {
        store.clearAll();
    }

    @Test
    void missingPasswordIsRejectedBeforeAConnection() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> new InventoryStore("jdbc:mysql://127.0.0.1/inventory", "inventory", ""));
        assertEquals("The database password is not configured.", error.getMessage());
    }

    @Test
    void quantityChangeRollsBackWhenTheRowIsMissingOrWouldGoNegative() throws Exception {
        long userId = store.createUser("clerk", "warehouse-pass");
        long otherId = store.createUser("other", "other-pass");
        long boxes = store.addItem("Shipping Boxes", 2, userId);
        long tape = store.addItem("Packing Tape", 5, userId);
        long otherItem = store.addItem("Gloves", 0, otherId);

        assertTrue(store.changeQuantity(userId, boxes, -1));
        assertEquals(1, store.findItem(userId, boxes).quantity);

        assertFalse(store.changeQuantity(userId, boxes, -5));
        assertEquals(1, store.findItem(userId, boxes).quantity);
        assertEquals(5, store.findItem(userId, tape).quantity);

        assertFalse(store.changeQuantity(userId, 999999L, -1));
        assertEquals(1, store.findItem(userId, boxes).quantity);

        assertFalse(store.changeQuantity(userId, otherItem, -1));
        assertEquals(0, store.findItem(otherId, otherItem).quantity);
        assertNull(store.findItem(userId, otherItem));
    }

    @Test
    void lowStockReturnsNameAndZeroForThatAccount() throws Exception {
        long userId = store.createUser("clerk", "warehouse-pass");
        long otherId = store.createUser("other", "other-pass");
        store.addItem("Shipping Boxes", 0, userId);
        store.addItem("Packing Tape", 4, userId);
        store.addItem("Gloves", 0, otherId);

        List<InventoryStore.Item> zeros = store.lowStock(userId);
        assertEquals(1, zeros.size());
        assertEquals("Shipping Boxes", zeros.get(0).name);
        assertEquals(0, zeros.get(0).quantity);
        assertEquals(userId, zeros.get(0).userId);
    }

    @Test
    void thePhonePathUsesTheSameTransaction() throws Exception {
        long userId = store.createUser("clerk", "warehouse-pass");
        long boxes = store.addItem("Shipping Boxes", 1, userId);
        InventoryServer server = new InventoryServer(store, 0);
        server.start();
        try {
            HttpClient client = HttpClient.newHttpClient();
            String token = login(client, server, "clerk", "warehouse-pass");

            HttpResponse<String> saved = post(client, server, "/quantity", token,
                    "itemId=" + boxes + "&delta=-1");
            assertEquals(200, saved.statusCode());
            assertEquals(0, store.findItem(userId, boxes).quantity);

            HttpResponse<String> rejected = post(client, server, "/quantity", token,
                    "itemId=" + boxes + "&delta=-1");
            assertEquals(409, rejected.statusCode());
            assertEquals(0, store.findItem(userId, boxes).quantity);

            HttpResponse<String> low = client.send(HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + server.port() + "/low-stock"))
                    .header("Authorization", "Bearer " + token)
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, low.statusCode());
            assertEquals("Shipping Boxes\t0\n", low.body());
        } finally {
            server.stop();
        }
    }

    @Test
    void otherAccountsRowsAreNeverListedChangedOrDeleted() throws Exception {
        long userId = store.createUser("clerk", "warehouse-pass");
        long otherId = store.createUser("other", "other-pass");
        long mine = store.addItem("Shipping Boxes", 3, userId);
        long theirs = store.addItem("Gloves", 0, otherId);

        List<InventoryStore.Item> listed = store.getItemsForUser(userId);
        assertEquals(1, listed.size());
        assertEquals(mine, listed.get(0).id);

        assertFalse(store.deleteItem(userId, theirs));
        assertEquals(0, store.findItem(otherId, theirs).quantity);
        assertFalse(store.deleteItem(otherId, mine));
        assertEquals(3, store.findItem(userId, mine).quantity);
        assertFalse(store.changeQuantity(otherId, mine, 10));
        assertEquals(3, store.findItem(userId, mine).quantity);
    }

    private static String login(HttpClient client, InventoryServer server, String username, String password)
            throws Exception {
        HttpResponse<String> reply = post(client, server, "/login", null,
                "username=" + username + "&password=" + password);
        assertEquals(200, reply.statusCode());
        String[] parts = reply.body().split("\t");
        assertEquals(2, parts.length);
        return parts[1];
    }

    private static HttpResponse<String> post(HttpClient client, InventoryServer server, String path,
            String token, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + server.port() + path))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        if (value == null || value.isEmpty()) {
            return fallback;
        }
        return value;
    }
}
