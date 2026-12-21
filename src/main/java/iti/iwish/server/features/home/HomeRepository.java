package iti.iwish.server.features.home;

import iti.iwish.server.common.database.Database;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** All dashboard reads share one repeatable-read transaction and actor-scoped predicates. */
public final class HomeRepository {
    private record BirthdayRow(String id, String name, LocalDate birthDate) {}

    public Home load(long actor, String query) throws SQLException {
        return Database.transaction(db -> {
            db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            db.setReadOnly(true);
            return load(db, actor, query);
        });
    }

    private Home load(Connection db, long actor, String query) throws SQLException {
        String name = displayName(db, actor);
        long wishes = count(db, "SELECT COUNT(*) FROM wish_items wi JOIN wishlists wl ON wl.id=wi.wishlist_id "
                + "WHERE wl.owner_id=? AND wl.status='ACTIVE' AND wi.status<>'REMOVED'", actor);
        List<Home.Birthday> birthdays = birthdays(db, actor);
        long birthdayCount = birthdays.size();
        if (birthdays.size() > 100) birthdays = birthdays.subList(0, 100);
        long giftCount = count(db, """
                SELECT COUNT(*) FROM wish_items wi JOIN wishlists wl ON wl.id=wi.wishlist_id
                WHERE wi.status='ACTIVE' AND wl.status='ACTIVE'
                AND EXISTS (SELECT 1 FROM contributions c JOIN contribution_requests cr ON cr.id=c.request_id
                            WHERE c.wish_item_id=wi.id AND cr.contributor_id=?)
                AND EXISTS (SELECT 1 FROM friendships f WHERE f.user_low_id=LEAST(?,wl.owner_id)
                            AND f.user_high_id=GREATEST(?,wl.owner_id) AND f.status='ACCEPTED')
                """, actor, actor, actor);
        return new Home(name, wishes, birthdayCount, giftCount, birthdays, gifts(db, actor),
                activity(db, actor), search(db, actor, query));
    }

    private String displayName(Connection db, long actor) throws SQLException {
        try (var q = db.prepareStatement("SELECT display_name FROM users WHERE id=?")) {
            q.setLong(1, actor);
            try (var rows = q.executeQuery()) { if (rows.next()) return rows.getString(1); }
        }
        throw new SQLException("Session user missing");
    }

    private List<Home.Birthday> birthdays(Connection db, long actor) throws SQLException {
        List<BirthdayRow> people = new ArrayList<>();
        try (var q = db.prepareStatement("""
                SELECT u.id,u.display_name,u.birth_date FROM friendships f JOIN users u
                  ON u.id=IF(f.user_low_id=?,f.user_high_id,f.user_low_id)
                WHERE f.status='ACCEPTED' AND (f.user_low_id=? OR f.user_high_id=?) AND u.birth_date IS NOT NULL
                """)) {
            bind(q, actor, actor, actor);
            try (var rows = q.executeQuery()) {
                while (rows.next()) people.add(new BirthdayRow(rows.getString(1), rows.getString(2),
                        rows.getDate(3).toLocalDate()));
            }
        }
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        return people.stream().map(p -> new Home.Birthday(p.id(), p.name(), HomeService.daysUntil(p.birthDate(), today)))
                .filter(p -> p.daysUntil() <= 30)
                .sorted(Comparator.comparingLong(Home.Birthday::daysUntil).thenComparingLong(p -> Long.parseLong(p.id())))
                .toList();
    }

    private List<Home.ProgressGift> gifts(Connection db, long actor) throws SQLException {
        List<Home.ProgressGift> gifts = new ArrayList<>();
        try (var q = db.prepareStatement("""
                SELECT wi.id,ci.name,u.id AS recipient_id,u.display_name,ci.image_url,wi.target_amount,wi.currency,
                  (SELECT COALESCE(SUM(c.amount),0) FROM contributions c WHERE c.wish_item_id=wi.id) AS funded_amount,
                  (SELECT MAX(c.created_at) FROM contributions c JOIN contribution_requests cr ON cr.id=c.request_id
                   WHERE c.wish_item_id=wi.id AND cr.contributor_id=?) AS my_latest
                FROM wish_items wi JOIN wishlists wl ON wl.id=wi.wishlist_id
                JOIN catalog_items ci ON ci.id=wi.catalog_item_id JOIN users u ON u.id=wl.owner_id
                WHERE wi.status='ACTIVE' AND wl.status='ACTIVE'
                AND EXISTS(SELECT 1 FROM contributions c JOIN contribution_requests cr ON cr.id=c.request_id
                           WHERE c.wish_item_id=wi.id AND cr.contributor_id=?)
                AND EXISTS(SELECT 1 FROM friendships f WHERE f.user_low_id=LEAST(?,wl.owner_id)
                           AND f.user_high_id=GREATEST(?,wl.owner_id) AND f.status='ACCEPTED')
                ORDER BY my_latest DESC,wi.id DESC LIMIT 100
                """)) {
            bind(q, actor, actor, actor, actor);
            try (var rows = q.executeQuery()) {
                while (rows.next()) gifts.add(new Home.ProgressGift(rows.getString("id"), rows.getString("name"),
                        rows.getString("recipient_id"), rows.getString("display_name"), rows.getString("image_url"),
                        rows.getBigDecimal("funded_amount").setScale(2).toPlainString(),
                        rows.getBigDecimal("target_amount").setScale(2).toPlainString(), rows.getString("currency")));
            }
        }
        return gifts;
    }

    private List<Home.Activity> activity(Connection db, long actor) throws SQLException {
        List<Home.Activity> events = new ArrayList<>();
        try (var q = db.prepareStatement("""
                SELECT kind,text,created_at,gift_id FROM (
                  SELECT n.kind AS kind,CASE n.kind WHEN 'GIFT_RECEIVED' THEN 'Your gift is ready'
                    ELSE 'A gift you helped fund is ready' END AS text,n.created_at AS created_at,
                    CAST(n.completion_id AS CHAR) AS gift_id,n.id AS event_id
                  FROM notifications n WHERE n.recipient_id=?
                  UNION ALL
                  SELECT 'FRIEND_ACCEPTED', 'A friendship was accepted', f.updated_at,NULL,f.id
                  FROM friendships f WHERE f.status='ACCEPTED' AND (f.user_low_id=? OR f.user_high_id=?)
                  UNION ALL
                  SELECT 'CONTRIBUTION', 'You contributed to a gift',c.created_at,NULL,c.id
                  FROM contributions c JOIN contribution_requests cr ON cr.id=c.request_id
                  WHERE cr.contributor_id=?
                  UNION ALL
                  SELECT 'DIRECT_MESSAGE','You received a message',m.created_at,NULL,m.id
                  FROM messages m JOIN conversations v ON v.id=m.conversation_id AND v.kind='DIRECT'
                  JOIN friendships f ON f.user_low_id=v.user_low_id AND f.user_high_id=v.user_high_id
                    AND f.status='ACCEPTED'
                  WHERE m.sender_id<>? AND (v.user_low_id=? OR v.user_high_id=?)
                ) activity ORDER BY created_at DESC,event_id DESC LIMIT 10
                """)) {
            bind(q, actor, actor, actor, actor, actor, actor, actor);
            try (var rows = q.executeQuery()) {
                while (rows.next()) events.add(new Home.Activity(rows.getString(1), rows.getString(2),
                        rows.getTimestamp(3).toInstant().toString(), rows.getString(4)));
            }
        }
        return events;
    }

    private List<Home.SearchResult> search(Connection db, long actor, String query) throws SQLException {
        if (query == null || query.isBlank()) return List.of();
        List<Home.SearchResult> results = new ArrayList<>();
        try (var q = db.prepareStatement("""
                SELECT kind,id,label,detail FROM (
                  SELECT 'FRIEND' AS kind,u.id AS id,u.display_name AS label,u.username AS detail
                  FROM friendships f JOIN users u ON u.id=IF(f.user_low_id=?,f.user_high_id,f.user_low_id)
                  WHERE f.status='ACCEPTED' AND (f.user_low_id=? OR f.user_high_id=?)
                    AND (LOCATE(LOWER(?),LOWER(u.display_name))>0 OR LOCATE(LOWER(?),LOWER(u.username))>0)
                  UNION ALL
                  SELECT 'WISH',wi.id,ci.name,wl.title
                  FROM wish_items wi JOIN wishlists wl ON wl.id=wi.wishlist_id
                  JOIN catalog_items ci ON ci.id=wi.catalog_item_id
                  WHERE wl.owner_id=? AND wl.status='ACTIVE' AND wi.status<>'REMOVED'
                    AND LOCATE(LOWER(?),LOWER(ci.name))>0
                ) matches ORDER BY kind,id LIMIT 20
                """)) {
            bind(q, actor, actor, actor, query, query, actor, query);
            try (var rows = q.executeQuery()) {
                while (rows.next()) results.add(new Home.SearchResult(rows.getString(1), rows.getString(2),
                        rows.getString(3), rows.getString(4)));
            }
        }
        return results;
    }

    private static long count(Connection db, String sql, long... values) throws SQLException {
        try (var q = db.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) q.setLong(i + 1, values[i]);
            try (var rows = q.executeQuery()) { rows.next(); return rows.getLong(1); }
        }
    }

    private static void bind(PreparedStatement q, Object... values) throws SQLException {
        for (int i = 0; i < values.length; i++) q.setObject(i + 1, values[i]);
    }
}
