package iti.iwish.server.features.personal_wish_list;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** SQL only. Every method uses the connection of the caller's transaction. */
public class WishlistRepository {

    public record WishList(long id, long ownerId, String title, String status) {}

    public record WishItem(long id, long wishlistId, String ownerId, String catalogItemId, String catalogName,
                           String imageUrl, String note, int priority, BigDecimal target, BigDecimal funded, String currency, String status) {}

    public record CatalogSnapshot(BigDecimal price, String currency) {}

    private static final String ITEM_SELECT = """
            SELECT w.id, w.wishlist_id, l.owner_id, w.catalog_item_id, c.name, c.image_url, w.note, w.priority, w.target_amount,
                   w.currency, w.status,
                   (SELECT COALESCE(SUM(k.amount), 0) FROM contributions k WHERE k.wish_item_id = w.id) AS funded
            FROM wish_items w
            JOIN wishlists l ON l.id = w.wishlist_id
            JOIN catalog_items c ON c.id = w.catalog_item_id
            """;

    // ---------- Wish list ----------

    public Optional<WishList> findList(Connection connection, long ownerId) throws SQLException {
        String sql = "SELECT id, owner_id, title, status FROM wishlists WHERE owner_id = ? FOR UPDATE";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, ownerId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                return Optional.of(new WishList(rows.getLong("id"), rows.getLong("owner_id"),
                        rows.getString("title"), rows.getString("status")));
            }
        }
    }

    public long insertList(Connection connection, long ownerId, String title) throws SQLException {
        String sql = "INSERT INTO wishlists (owner_id, title) VALUES (?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, ownerId);
            statement.setString(2, title);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    /** Used both to rename a list and to reopen a deleted one (status ACTIVE). */
    public void updateList(Connection connection, long listId, String title, String status) throws SQLException {
        String sql = "UPDATE wishlists SET title = ?, status = ? WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, title);
            statement.setString(2, status);
            statement.setLong(3, listId);
            statement.executeUpdate();
        }
    }

    /** Locks the list entries in ascending id order and says whether one of them has money in it. */
    public boolean hasLockedEntries(Connection connection, long listId) throws SQLException {
        String lock = "SELECT id FROM wish_items WHERE wishlist_id = ? AND status <> 'REMOVED' ORDER BY id FOR UPDATE";
        try (PreparedStatement statement = connection.prepareStatement(lock)) {
            statement.setLong(1, listId);
            statement.executeQuery().close();
        }
        String sql = """
                SELECT 1 FROM wish_items w
                WHERE w.wishlist_id = ? AND w.status <> 'REMOVED'
                  AND (w.status = 'FUNDED'
                       OR EXISTS (SELECT 1 FROM contributions k WHERE k.wish_item_id = w.id)
                       OR EXISTS (SELECT 1 FROM gift_completions g WHERE g.wish_item_id = w.id))
                LIMIT 1
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, listId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        }
    }

    public void removeAllItems(Connection connection, long listId) throws SQLException {
        String sql = "UPDATE wish_items SET status = 'REMOVED' WHERE wishlist_id = ? AND status <> 'REMOVED'";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, listId);
            statement.executeUpdate();
        }
    }

    // ---------- Wish items ----------

    public Optional<CatalogSnapshot> findActiveCatalogItem(Connection connection, long catalogItemId) throws SQLException {
        String sql = "SELECT price, currency FROM catalog_items WHERE id = ? AND active = TRUE";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, catalogItemId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                return Optional.of(new CatalogSnapshot(rows.getBigDecimal("price"), rows.getString("currency")));
            }
        }
    }

    public long insertItem(Connection connection, long listId, long catalogItemId, CatalogSnapshot snapshot,
                           String note, int priority) throws SQLException {
        String sql = "INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, currency, note, priority) VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, listId);
            statement.setLong(2, catalogItemId);
            statement.setBigDecimal(3, snapshot.price());
            statement.setString(4, snapshot.currency());
            statement.setString(5, note);
            statement.setInt(6, priority);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public Optional<WishItem> findItem(Connection connection, long itemId, boolean lock) throws SQLException {
        String sql = ITEM_SELECT + " WHERE w.id = ? AND w.status <> 'REMOVED'" + (lock ? " FOR UPDATE" : "");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, itemId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(mapItem(rows)) : Optional.empty();
            }
        }
    }

    public List<WishItem> findItems(Connection connection, long listId, long afterId, int limit) throws SQLException {
        String sql = ITEM_SELECT + " WHERE w.wishlist_id = ? AND w.status <> 'REMOVED' AND w.id > ? ORDER BY w.id LIMIT ?";
        List<WishItem> items = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, listId);
            statement.setLong(2, afterId);
            statement.setInt(3, limit);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) items.add(mapItem(rows));
            }
        }
        return items;
    }

    public List<WishItem> findActiveItems(Connection connection, long listId, long afterId, int limit) throws SQLException {
        String sql = ITEM_SELECT + " WHERE w.wishlist_id = ? AND w.status = 'ACTIVE' AND w.id > ? ORDER BY w.id LIMIT ?";
        List<WishItem> items = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, listId);
            statement.setLong(2, afterId);
            statement.setInt(3, limit);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) items.add(mapItem(rows));
            }
        }
        return items;
    }

    public boolean hasAcceptedFriendship(Connection connection, long userA, long userB) throws SQLException {
        long low = Math.min(userA, userB);
        long high = Math.max(userA, userB);
        String sql = "SELECT 1 FROM friendships WHERE user_low_id = ? AND user_high_id = ? AND status = 'ACCEPTED'";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, low);
            statement.setLong(2, high);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        }
    }

    public void updateItem(Connection connection, long itemId, String note, int priority) throws SQLException {
        String sql = "UPDATE wish_items SET note = ?, priority = ? WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, note);
            statement.setInt(2, priority);
            statement.setLong(3, itemId);
            statement.executeUpdate();
        }
    }

    public boolean hasContributionsOrCompletion(Connection connection, long itemId) throws SQLException {
        String sql = """
                SELECT 1 WHERE EXISTS (SELECT 1 FROM contributions WHERE wish_item_id = ?)
                            OR EXISTS (SELECT 1 FROM gift_completions WHERE wish_item_id = ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, itemId);
            statement.setLong(2, itemId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        }
    }

    public void removeItem(Connection connection, long itemId) throws SQLException {
        String sql = "UPDATE wish_items SET status = 'REMOVED' WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, itemId);
            statement.executeUpdate();
        }
    }

    private WishItem mapItem(ResultSet rows) throws SQLException {
        return new WishItem(rows.getLong("id"), rows.getLong("wishlist_id"), String.valueOf(rows.getLong("owner_id")),
                String.valueOf(rows.getLong("catalog_item_id")), rows.getString("name"), rows.getString("image_url"),
                rows.getString("note"), rows.getInt("priority"),
                rows.getBigDecimal("target_amount"), rows.getBigDecimal("funded"), rows.getString("currency"),
                rows.getString("status"));
    }
}
