package iti.iwish.server.features.chat.data;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

/** Only what secret chat (F11) needs to know about a wish item. */
public class WishItemRepository {

    /** The owner of an item that can still have a secret chat: item ACTIVE or FUNDED, list not deleted. */
    public Optional<Long> findOwnerOfOpenItem(Connection db, long wishItemId) throws SQLException {
        return Sql.findOne(db, """
                SELECT wl.owner_id
                FROM wish_items wi JOIN wishlists wl ON wl.id = wi.wishlist_id
                WHERE wi.id=? AND wi.status IN ('ACTIVE', 'FUNDED') AND wl.status='ACTIVE'
                """, row -> row.getLong("owner_id"), wishItemId);
    }
}
