/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package iti.iwish.server.features.contributions;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class ContributionsRepository {

    public record WishItemFunding(
            long id,
            long wishlistId,
            long ownerId,
            BigDecimal targetAmount,
            String currency,
            String itemStatus,
            String wishlistStatus
    ) {}

    public record ContributionRequest(
            long id,
            byte[] requestHash
    ) {}

    public record Allocation(
            long contributionId,
            long wishItemId,
            BigDecimal amount
    ) {}

    public record ContributionReceipt(
            long id,
            List<Allocation> allocations,
            List<Long> completedWishItemIds
    ) {}

    /*
     * Locks the friendship row so that a concurrent friendship removal
     * cannot pass unnoticed while this contribution transaction is running.
     */
    public boolean lockAcceptedFriendship(
            Connection db,
            long contributorId,
            long ownerId
    ) throws SQLException {

        long lowId = Math.min(contributorId, ownerId);
        long highId = Math.max(contributorId, ownerId);

        String sql = """
                SELECT id
                FROM friendships
                WHERE user_low_id = ?
                  AND user_high_id = ?
                  AND status = 'ACCEPTED'
                FOR UPDATE
                """;

        try (PreparedStatement query = db.prepareStatement(sql)) {
            query.setLong(1, lowId);
            query.setLong(2, highId);

            try (ResultSet result = query.executeQuery()) {
                return result.next();
            }
        }
    }

    /*
     * Locks the wish item and its wishlist.
     * Call this before checking the current funded amount.
     */
    public Optional<WishItemFunding> lockWishItem(
            Connection db,
            long wishItemId
    ) throws SQLException {

        String sql = """
                SELECT
                    wi.id,
                    wi.wishlist_id,
                    w.owner_id,
                    wi.target_amount,
                    wi.currency,
                    wi.status AS item_status,
                    w.status AS wishlist_status
                FROM wish_items wi
                JOIN wishlists w ON w.id = wi.wishlist_id
                WHERE wi.id = ?
                FOR UPDATE
                """;

        try (PreparedStatement query = db.prepareStatement(sql)) {
            query.setLong(1, wishItemId);

            try (ResultSet result = query.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }

                return Optional.of(new WishItemFunding(
                        result.getLong("id"),
                        result.getLong("wishlist_id"),
                        result.getLong("owner_id"),
                        result.getBigDecimal("target_amount"),
                        result.getString("currency"),
                        result.getString("item_status"),
                        result.getString("wishlist_status")
                ));
            }
        }
    }

    /*
     * Gets the total amount already contributed to a wish item.
     *
     * This is a locking read. The wish item itself must already be locked
     * by lockWishItem() in the same transaction.
     */
    public BigDecimal getFundedAmount(
            Connection db,
            long wishItemId
    ) throws SQLException {

        String sql = """
                SELECT amount
                FROM contributions
                WHERE wish_item_id = ?
                FOR UPDATE
                """;

        BigDecimal total = BigDecimal.ZERO;

        try (PreparedStatement query = db.prepareStatement(sql)) {
            query.setLong(1, wishItemId);

            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    total = total.add(result.getBigDecimal("amount"));
                }
            }
        }

        return total;
    }

    /*
     * Finds a previous request using the contributor and idempotency key.
     * This is used when the client retries a request after a timeout.
     */
    public Optional<ContributionRequest> findRequest(
            Connection db,
            long contributorId,
            String idempotencyKey
    ) throws SQLException {

        String sql = """
                SELECT id, request_hash
                FROM contribution_requests
                WHERE contributor_id = ?
                  AND idempotency_key = ?
                FOR UPDATE
                """;

        try (PreparedStatement query = db.prepareStatement(sql)) {
            query.setLong(1, contributorId);
            query.setString(2, idempotencyKey);

            try (ResultSet result = query.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }

                return Optional.of(new ContributionRequest(
                        result.getLong("id"),
                        result.getBytes("request_hash")
                ));
            }
        }
    }

    /*
     * Creates one request record for the complete contribution operation.
     * requestHash must be the SHA-256 hash of the normalized allocations.
     */
    public long createRequest(
            Connection db,
            long contributorId,
            String idempotencyKey,
            byte[] requestHash
    ) throws SQLException {

        String sql = """
                INSERT INTO contribution_requests
                    (contributor_id, idempotency_key, request_hash)
                VALUES (?, ?, ?)
                """;

        try (PreparedStatement query = db.prepareStatement(
                sql,
                Statement.RETURN_GENERATED_KEYS
        )) {
            query.setLong(1, contributorId);
            query.setString(2, idempotencyKey);
            query.setBytes(3, requestHash);
            query.executeUpdate();

            try (ResultSet keys = query.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException(
                            "Could not retrieve the contribution request ID."
                    );
                }

                return keys.getLong(1);
            }
        }
    }

    /*
     * Saves one allocation belonging to a contribution request.
     */
    public long createAllocation(
            Connection db,
            long requestId,
            long wishItemId,
            BigDecimal amount
    ) throws SQLException {

        String sql = """
                INSERT INTO contributions
                    (request_id, wish_item_id, amount)
                VALUES (?, ?, ?)
                """;

        try (PreparedStatement query = db.prepareStatement(
                sql,
                Statement.RETURN_GENERATED_KEYS
        )) {
            query.setLong(1, requestId);
            query.setLong(2, wishItemId);
            query.setBigDecimal(3, amount);
            query.executeUpdate();

            try (ResultSet keys = query.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException(
                            "Could not retrieve the contribution ID."
                    );
                }

                return keys.getLong(1);
            }
        }
    }

    /*
     * Changes an item to FUNDED after its total reaches its target amount.
     */
    public void markWishItemFunded(
            Connection db,
            long wishItemId
    ) throws SQLException {

        String sql = """
                UPDATE wish_items
                SET status = 'FUNDED'
                WHERE id = ?
                  AND status = 'ACTIVE'
                """;

        try (PreparedStatement query = db.prepareStatement(sql)) {
            query.setLong(1, wishItemId);

            if (query.executeUpdate() != 1) {
                throw new SQLException(
                        "Could not mark the wish item as funded."
                );
            }
        }
    }

    /*
     * Creates the F08 gift-completion record.
     * The database guarantees one completion per wish item.
     */
    public long createGiftCompletion(
            Connection db,
            long wishItemId,
            long requestId
    ) throws SQLException {

        String sql = """
                INSERT INTO gift_completions
                    (wish_item_id, trigger_request_id)
                VALUES (?, ?)
                """;

        try (PreparedStatement query = db.prepareStatement(
                sql,
                Statement.RETURN_GENERATED_KEYS
        )) {
            query.setLong(1, wishItemId);
            query.setLong(2, requestId);
            query.executeUpdate();

            try (ResultSet keys = query.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException(
                            "Could not retrieve the gift completion ID."
                    );
                }

                return keys.getLong(1);
            }
        }
    }

    /*
     * Creates notifications for:
     * 1. Every distinct contributor to this completed wish item.
     * 2. The owner of the wishlist.
     *
     * INSERT IGNORE works with the unique notification constraint, preventing
     * duplicate notifications for the same recipient, completion and kind.
     */
    public void createGiftNotifications(
            Connection db,
            long completionId,
            long wishItemId,
            long ownerId
    ) throws SQLException {

        String contributorSql = """
                INSERT IGNORE INTO notifications
                    (recipient_id, completion_id, kind)
                SELECT DISTINCT
                    cr.contributor_id,
                    ?,
                    'GIFT_FUNDED'
                FROM contributions c
                JOIN contribution_requests cr
                    ON cr.id = c.request_id
                WHERE c.wish_item_id = ?
                  AND cr.contributor_id <> ?
                """;

        try (PreparedStatement query = db.prepareStatement(contributorSql)) {
            query.setLong(1, completionId);
            query.setLong(2, wishItemId);
            query.setLong(3, ownerId);
            query.executeUpdate();
        }

        String ownerSql = """
                INSERT IGNORE INTO notifications
                    (recipient_id, completion_id, kind)
                VALUES (?, ?, 'GIFT_RECEIVED')
                """;

        try (PreparedStatement query = db.prepareStatement(ownerSql)) {
            query.setLong(1, ownerId);
            query.setLong(2, completionId);
            query.executeUpdate();
        }
    }

    /*
     * Reconstructs the immutable receipt for a contribution request.
     * completedWishItemIds only includes completions created by this request.
     */
    public ContributionReceipt findReceipt(
            Connection db,
            long requestId
    ) throws SQLException {

        List<Allocation> allocations = new ArrayList<>();

        String allocationSql = """
                SELECT id, wish_item_id, amount
                FROM contributions
                WHERE request_id = ?
                ORDER BY wish_item_id ASC
                """;

        try (PreparedStatement query = db.prepareStatement(allocationSql)) {
            query.setLong(1, requestId);

            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    allocations.add(new Allocation(
                            result.getLong("id"),
                            result.getLong("wish_item_id"),
                            result.getBigDecimal("amount")
                    ));
                }
            }
        }

        List<Long> completedWishItemIds = new ArrayList<>();

        String completionSql = """
                SELECT wish_item_id
                FROM gift_completions
                WHERE trigger_request_id = ?
                ORDER BY wish_item_id ASC
                """;

        try (PreparedStatement query = db.prepareStatement(completionSql)) {
            query.setLong(1, requestId);

            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    completedWishItemIds.add(
                            result.getLong("wish_item_id")
                    );
                }
            }
        }

        return new ContributionReceipt(
                requestId,
                allocations,
                completedWishItemIds
        );
    }

    /*
     * Finds a contribution request by its ID.
     * The caller must check that contributorId owns the request.
     */
    public Optional<Long> findRequestOwner(
            Connection db,
            long requestId
    ) throws SQLException {

        String sql = """
                SELECT contributor_id
                FROM contribution_requests
                WHERE id = ?
                """;

        try (PreparedStatement query = db.prepareStatement(sql)) {
            query.setLong(1, requestId);

            try (ResultSet result = query.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }

                return Optional.of(result.getLong("contributor_id"));
            }
        }
    }
    
    public Optional<Long> findWishItemOwner(
        Connection db,
        long wishItemId
) throws SQLException {

    String sql = """
            SELECT w.owner_id
            FROM wish_items wi
            JOIN wishlists w ON w.id = wi.wishlist_id
            WHERE wi.id = ?
            """;

    try (PreparedStatement query = db.prepareStatement(sql)) {

        query.setLong(1, wishItemId);

        try (ResultSet result = query.executeQuery()) {

            if (!result.next()) {
                return Optional.empty();
            }

            return Optional.of(result.getLong("owner_id"));
        }
    }
}
}