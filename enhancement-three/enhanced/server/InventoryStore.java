import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Users and inventory on MySQL. The database password is passed in.
 * It is not stored in this file.
 * A quantity change is one transaction. It rolls back when the row is
 * missing or the quantity would go below zero.
 */
public final class InventoryStore implements AutoCloseable {

    public static final class Item {
        public final long id;
        public final String name;
        public final int quantity;
        public final long userId;

        public Item(long id, String name, int quantity, long userId) {
            this.id = id;
            this.name = name;
            this.quantity = quantity;
            this.userId = userId;
        }
    }

    private final String jdbcUrl;
    private final String user;
    private final String password;

    public InventoryStore(String jdbcUrl, String user, String password) {
        if (password == null || password.isEmpty()) {
            throw new IllegalStateException("The database password is not configured.");
        }
        this.jdbcUrl = jdbcUrl;
        this.user = user;
        this.password = password;
    }

    /**
     * Reads the host, database, user, and password from the environment.
     * INVENTORY_DB_PASSWORD is required.
     */
    public static InventoryStore connectFromEnvironment() {
        String password = System.getenv("INVENTORY_DB_PASSWORD");
        String host = valueOrDefault("INVENTORY_DB_HOST", "127.0.0.1");
        String port = valueOrDefault("INVENTORY_DB_PORT", "3306");
        String name = valueOrDefault("INVENTORY_DB_NAME", "inventory");
        String user = valueOrDefault("INVENTORY_DB_USER", "inventory");
        String url = "jdbc:mysql://" + host + ":" + port + "/" + name
                + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=UTF-8";
        return new InventoryStore(url, user, password);
    }

    public void ensureSchema() throws SQLException {
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS users ("
                    + "id BIGINT PRIMARY KEY AUTO_INCREMENT, "
                    + "username VARCHAR(64) NOT NULL UNIQUE, "
                    + "password VARCHAR(255) NOT NULL"
                    + ") ENGINE=InnoDB");
            statement.execute("CREATE TABLE IF NOT EXISTS inventory ("
                    + "id BIGINT PRIMARY KEY AUTO_INCREMENT, "
                    + "item_name VARCHAR(100) NOT NULL, "
                    + "quantity INT NOT NULL, "
                    + "user_id BIGINT NOT NULL, "
                    + "CONSTRAINT fk_inventory_user FOREIGN KEY (user_id) REFERENCES users(id)"
                    + ") ENGINE=InnoDB");
        }
    }

    public void clearAll() throws SQLException {
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            statement.execute("DELETE FROM inventory");
            statement.execute("DELETE FROM users");
        }
    }

    public boolean usernameExists(String username) throws SQLException {
        try (Connection connection = open();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT id FROM users WHERE username = ?")) {
            statement.setString(1, username);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        }
    }

    /**
     * @return the new user id, or -1 when that username is already stored
     */
    public long createUser(String username, String password) throws SQLException {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            return -1;
        }
        try (Connection connection = open();
                PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO users (username, password) VALUES (?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, username);
            statement.setString(2, password);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
        } catch (SQLException exception) {
            if (isDuplicate(exception)) {
                return -1;
            }
            throw exception;
        }
        return -1;
    }

    /**
     * @return the user id when the pair matches, or -1 when it does not
     */
    public long authenticateUser(String username, String password) throws SQLException {
        try (Connection connection = open();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT id FROM users WHERE username = ? AND password = ?")) {
            statement.setString(1, username);
            statement.setString(2, password);
            try (ResultSet rows = statement.executeQuery()) {
                if (rows.next()) {
                    return rows.getLong(1);
                }
            }
        }
        return -1;
    }

    /**
     * @return the new item id, or -1 when the user is missing or the quantity is negative
     */
    public long addItem(String name, int quantity, long userId) throws SQLException {
        if (name == null || name.isBlank() || quantity < 0) {
            return -1;
        }
        try (Connection connection = open();
                PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO inventory (item_name, quantity, user_id) VALUES (?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, name.trim());
            statement.setInt(2, quantity);
            statement.setLong(3, userId);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
        } catch (SQLException exception) {
            if (isMissingParent(exception)) {
                return -1;
            }
            throw exception;
        }
        return -1;
    }

    /**
     * Applies delta to one item owned by userId.
     * Rolls back when that row is missing or the result would be negative.
     */
    public boolean changeQuantity(long userId, long itemId, int delta) throws SQLException {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                int quantity;
                try (PreparedStatement select = connection.prepareStatement(
                        "SELECT quantity FROM inventory WHERE id = ? AND user_id = ? FOR UPDATE")) {
                    select.setLong(1, itemId);
                    select.setLong(2, userId);
                    try (ResultSet rows = select.executeQuery()) {
                        if (!rows.next()) {
                            connection.rollback();
                            return false;
                        }
                        quantity = rows.getInt(1);
                    }
                }
                long next = (long) quantity + delta;
                if (next < 0 || next > Integer.MAX_VALUE) {
                    connection.rollback();
                    return false;
                }
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE inventory SET quantity = quantity + ? WHERE id = ? AND user_id = ?")) {
                    update.setInt(1, delta);
                    update.setLong(2, itemId);
                    update.setLong(3, userId);
                    int rows = update.executeUpdate();
                    if (rows != 1) {
                        connection.rollback();
                        return false;
                    }
                }
                connection.commit();
                return true;
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public boolean deleteItem(long userId, long itemId) throws SQLException {
        try (Connection connection = open();
                PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM inventory WHERE id = ? AND user_id = ?")) {
            statement.setLong(1, itemId);
            statement.setLong(2, userId);
            return statement.executeUpdate() == 1;
        }
    }

    public List<Item> getItemsForUser(long userId) throws SQLException {
        List<Item> items = new ArrayList<>();
        try (Connection connection = open();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT id, item_name, quantity, user_id FROM inventory "
                                + "WHERE user_id = ? ORDER BY item_name")) {
            statement.setLong(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    items.add(readItem(rows));
                }
            }
        }
        return items;
    }

    /**
     * Names and quantities at zero for this account.
     */
    public List<Item> lowStock(long userId) throws SQLException {
        List<Item> items = new ArrayList<>();
        try (Connection connection = open();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT id, item_name, quantity, user_id FROM inventory "
                                + "WHERE user_id = ? AND quantity = 0 ORDER BY item_name")) {
            statement.setLong(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    items.add(readItem(rows));
                }
            }
        }
        return items;
    }

    public Item findItem(long userId, long itemId) throws SQLException {
        try (Connection connection = open();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT id, item_name, quantity, user_id FROM inventory "
                                + "WHERE id = ? AND user_id = ?")) {
            statement.setLong(1, itemId);
            statement.setLong(2, userId);
            try (ResultSet rows = statement.executeQuery()) {
                if (rows.next()) {
                    return readItem(rows);
                }
            }
        }
        return null;
    }

    @Override
    public void close() {
        // Each call opens its own connection.
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, user, password);
    }

    private static Item readItem(ResultSet rows) throws SQLException {
        return new Item(
                rows.getLong("id"),
                rows.getString("item_name"),
                rows.getInt("quantity"),
                rows.getLong("user_id"));
    }

    private static boolean isDuplicate(SQLException exception) {
        return exception.getErrorCode() == 1062;
    }

    private static boolean isMissingParent(SQLException exception) {
        return exception.getErrorCode() == 1452;
    }

    private static String valueOrDefault(String name, String fallback) {
        String value = System.getenv(name);
        if (value == null || value.isEmpty()) {
            return fallback;
        }
        return value;
    }
}
