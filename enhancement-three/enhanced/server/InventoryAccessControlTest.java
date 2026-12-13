import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * User A holds a valid token. These tests prove that token cannot read or
 * change anything that belongs to user B, over the same HTTP calls the phone uses.
 */
class InventoryAccessControlTest {

    private static InventoryStore store;

    private InventoryServer server;
    private HttpClient client;
    private long aliceId;
    private long bobId;
    private long aliceItem;
    private long bobItem;
    private long bobZeroItem;
    private String aliceToken;

    @BeforeAll
    static void openStore() throws Exception {
        String url = "jdbc:mysql://" + env("INVENTORY_DB_HOST", "127.0.0.1")
                + ":" + env("INVENTORY_DB_PORT", "3306")
                + "/" + env("INVENTORY_DB_NAME", "inventory")
                + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=UTF-8";
        store = new InventoryStore(url, env("INVENTORY_DB_USER", "inventory"),
                System.getenv("INVENTORY_DB_PASSWORD"));
        store.ensureSchema();
    }

    @BeforeEach
    void startServerWithTwoAccounts() throws Exception {
        store.clearAll();
        aliceId = store.createUser("alice", "alice-pass");
        bobId = store.createUser("bob", "bob-pass");
        aliceItem = store.addItem("Shipping Boxes", 5, aliceId);
        bobItem = store.addItem("Packing Tape", 5, bobId);
        bobZeroItem = store.addItem("Gloves", 0, bobId);

        server = new InventoryServer(store, 0);
        server.start();
        client = HttpClient.newHttpClient();
        aliceToken = login("alice", "alice-pass");
    }

    @AfterEach
    void stopServerAndEmptyTables() throws Exception {
        server.stop();
        store.clearAll();
    }

    @Test
    void loginReturnsTheUserIdAndARandomToken() throws Exception {
        HttpResponse<String> reply = post("/login", null, "username=alice&password=alice-pass");
        assertEquals(200, reply.statusCode());
        String[] parts = reply.body().split("\t");
        assertEquals(2, parts.length);
        assertEquals(Long.toString(aliceId), parts[0]);
        assertEquals(64, parts[1].length());

        assertEquals(401, post("/login", null, "username=alice&password=wrong").statusCode());
    }

    @Test
    void everyProtectedCallNeedsAToken() throws Exception {
        assertEquals(401, get("/items", null).statusCode());
        assertEquals(401, get("/low-stock", null).statusCode());
        assertEquals(401, post("/items", null, "name=Pens&quantity=1").statusCode());
        assertEquals(401, post("/quantity", null, "itemId=" + aliceItem + "&delta=-1").statusCode());
        assertEquals(401, post("/delete", null, "itemId=" + aliceItem).statusCode());

        assertEquals(5, store.findItem(aliceId, aliceItem).quantity);
        assertEquals(1, store.getItemsForUser(aliceId).size());
    }

    @Test
    void aUserIdIsNotAToken() throws Exception {
        // The old app sent the user id as its only credential. That must not work now.
        assertEquals(401, get("/items", Long.toString(bobId)).statusCode());
        assertEquals(401, get("/items?userId=" + bobId, null).statusCode());
        assertEquals(401, get("/items", "not-a-real-token").statusCode());
    }

    @Test
    void listShowsOnlyTheTokenOwnersItems() throws Exception {
        HttpResponse<String> reply = get("/items", aliceToken);
        assertEquals(200, reply.statusCode());
        assertTrue(reply.body().contains("Shipping Boxes"));
        assertFalse(reply.body().contains("Packing Tape"));
        assertFalse(reply.body().contains("Gloves"));
    }

    @Test
    void listAsAnotherUserIsForbidden() throws Exception {
        HttpResponse<String> reply = get("/items?userId=" + bobId, aliceToken);
        assertEquals(403, reply.statusCode());
        assertFalse(reply.body().contains("Packing Tape"));
    }

    @Test
    void lowStockShowsOnlyTheTokenOwnersItems() throws Exception {
        store.addItem("Pens", 0, aliceId);
        HttpResponse<String> reply = get("/low-stock", aliceToken);
        assertEquals(200, reply.statusCode());
        assertEquals("Pens\t0\n", reply.body());
    }

    @Test
    void lowStockAsAnotherUserIsForbidden() throws Exception {
        HttpResponse<String> reply = get("/low-stock?userId=" + bobId, aliceToken);
        assertEquals(403, reply.statusCode());
        assertFalse(reply.body().contains("Gloves"));
    }

    @Test
    void addGoesToTheTokenOwnerAndNeverToAnotherAccount() throws Exception {
        HttpResponse<String> forbidden = post("/items", aliceToken,
                "userId=" + bobId + "&name=Planted&quantity=9");
        assertEquals(403, forbidden.statusCode());
        assertEquals(2, store.getItemsForUser(bobId).size());

        HttpResponse<String> saved = post("/items", aliceToken, "name=Pens&quantity=2");
        assertEquals(200, saved.statusCode());
        long newId = Long.parseLong(saved.body());
        assertNotNull(store.findItem(aliceId, newId));
        assertNull(store.findItem(bobId, newId));
        assertEquals(2, store.getItemsForUser(bobId).size());
    }

    @Test
    void quantityChangeAsAnotherUserIsForbidden() throws Exception {
        HttpResponse<String> reply = post("/quantity", aliceToken,
                "userId=" + bobId + "&itemId=" + bobItem + "&delta=-1");
        assertEquals(403, reply.statusCode());
        assertEquals(5, store.findItem(bobId, bobItem).quantity);
    }

    @Test
    void quantityChangeOnAnotherUsersItemIsNotFound() throws Exception {
        HttpResponse<String> reply = post("/quantity", aliceToken,
                "itemId=" + bobItem + "&delta=-1");
        assertEquals(404, reply.statusCode());
        assertEquals(5, store.findItem(bobId, bobItem).quantity);

        HttpResponse<String> raise = post("/quantity", aliceToken,
                "itemId=" + bobZeroItem + "&delta=100");
        assertEquals(404, raise.statusCode());
        assertEquals(0, store.findItem(bobId, bobZeroItem).quantity);
    }

    @Test
    void deleteAsAnotherUserIsForbidden() throws Exception {
        HttpResponse<String> reply = post("/delete", aliceToken,
                "userId=" + bobId + "&itemId=" + bobItem);
        assertEquals(403, reply.statusCode());
        assertNotNull(store.findItem(bobId, bobItem));
    }

    @Test
    void deleteOfAnotherUsersItemIsNotFound() throws Exception {
        HttpResponse<String> reply = post("/delete", aliceToken, "itemId=" + bobItem);
        assertEquals(404, reply.statusCode());
        assertNotNull(store.findItem(bobId, bobItem));
        assertNotNull(store.findItem(aliceId, aliceItem));
    }

    @Test
    void theOwnersRequestsStillWorkWithOrWithoutTheirOwnUserId() throws Exception {
        assertEquals(200, get("/items?userId=" + aliceId, aliceToken).statusCode());
        assertEquals(200, post("/quantity", aliceToken,
                "userId=" + aliceId + "&itemId=" + aliceItem + "&delta=-2").statusCode());
        assertEquals(3, store.findItem(aliceId, aliceItem).quantity);
        assertEquals(200, post("/delete", aliceToken, "itemId=" + aliceItem).statusCode());
        assertNull(store.findItem(aliceId, aliceItem));
    }

    @Test
    void twoLoginsGetTwoSeparateAccounts() throws Exception {
        String bobToken = login("bob", "bob-pass");
        HttpResponse<String> reply = get("/items", bobToken);
        assertTrue(reply.body().contains("Packing Tape"));
        assertFalse(reply.body().contains("Shipping Boxes"));

        assertEquals(404, post("/delete", bobToken, "itemId=" + aliceItem).statusCode());
        assertNotNull(store.findItem(aliceId, aliceItem));
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        assertEquals(200, get("/items", aliceToken).statusCode());
        assertEquals(200, post("/logout", aliceToken, "").statusCode());
        assertEquals(401, get("/items", aliceToken).statusCode());
    }

    private String login(String username, String password) throws Exception {
        HttpResponse<String> reply = post("/login", null, "username=" + username + "&password=" + password);
        assertEquals(200, reply.statusCode());
        return reply.body().split("\t")[1];
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + server.port() + path))
                .GET();
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String token, String body) throws Exception {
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
