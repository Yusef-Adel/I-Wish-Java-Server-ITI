package iti.iwish.server.features.personal_wish_list;

import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.ApiException;
import iti.iwish.server.features.personal_wish_list.WishlistRepository.CatalogSnapshot;
import iti.iwish.server.features.personal_wish_list.WishlistRepository.WishItem;
import iti.iwish.server.features.personal_wish_list.WishlistRepository.WishList;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** F04 rules: a user only ever touches their own list; entries with money in them are locked. */
public class WishlistService {

    public record ItemsPage(List<WishItem> items, String nextAfterId) {}

    public record Created(WishList list, boolean created) {}

    private final WishlistRepository repository;

    public WishlistService() {
        this(new WishlistRepository());
    }

    public WishlistService(WishlistRepository repository) {
        this.repository = repository;
    }

    // ---------- Wish list ----------

    public WishList getList(long user) throws SQLException {
        return Database.transaction(c -> activeList(c, user));
    }

    public WishList getFriendList(long actor, long friendUserId) throws SQLException {
        return Database.transaction(c -> {
            requireAcceptedFriend(c, actor, friendUserId);
            return repository.findList(c, friendUserId).filter(l -> l.status().equals("ACTIVE"))
                    .orElseThrow(() -> new ApiException(404, "NOT_FOUND", "Your friend does not have an active wish list yet."));
        });
    }

    public ItemsPage listFriendItems(long actor, long friendUserId, long afterId, int limit) throws SQLException {
        return Database.transaction(c -> {
            requireAcceptedFriend(c, actor, friendUserId);
            WishList list = repository.findList(c, friendUserId).orElse(null);
            if (list == null || !list.status().equals("ACTIVE")) return new ItemsPage(List.of(), null);

            List<WishItem> items = repository.findActiveItems(c, list.id(), afterId, limit + 1);
            if (items.size() <= limit) return new ItemsPage(items, null);
            List<WishItem> page = items.subList(0, limit);
            return new ItemsPage(page, String.valueOf(page.getLast().id()));
        });
    }

    private void requireAcceptedFriend(Connection c, long actor, long friendUserId) throws SQLException {
        if (actor == friendUserId || !repository.hasAcceptedFriendship(c, actor, friendUserId)) {
            throw new ApiException(403, "FORBIDDEN", "You can only view the wish list of an accepted friend.");
        }
    }

    public WishList createList(long user, String title) throws SQLException {
        String cleanTitle = clean(title, 1, 100, "title");
        return Database.transaction(c -> {
            WishList list = repository.findList(c, user).orElse(null);
            if (list == null) {
                long id = repository.insertList(c, user, cleanTitle);
                return new WishList(id, user, cleanTitle, "ACTIVE");
            }
            if (list.status().equals("ACTIVE")) {
                throw new ApiException(409, "REQUEST_CONFLICT", "You already have a wish list.");
            }
            repository.updateList(c, list.id(), cleanTitle, "ACTIVE");
            return new WishList(list.id(), user, cleanTitle, "ACTIVE");
        });
    }

    public WishList renameList(long user, String title) throws SQLException {
        String cleanTitle = clean(title, 1, 100, "title");
        return Database.transaction(c -> {
            WishList list = activeList(c, user);
            repository.updateList(c, list.id(), cleanTitle, "ACTIVE");
            return new WishList(list.id(), user, cleanTitle, "ACTIVE");
        });
    }

    public void deleteList(long user) throws SQLException {
        Database.transaction(c -> {
            WishList list = activeList(c, user);
            if (repository.hasLockedEntries(c, list.id())) {
                throw new ApiException(409, "WISH_LOCKED", "A gift in this list already has contributions.");
            }
            repository.removeAllItems(c, list.id());
            repository.updateList(c, list.id(), list.title(), "DELETED");
            return null;
        });
    }

    // ---------- Wish items ----------

    public ItemsPage listItems(long user, long afterId, int limit) throws SQLException {
        return Database.transaction(c -> {
            WishList list = repository.findList(c, user).orElse(null);
            if (list == null || !list.status().equals("ACTIVE")) return new ItemsPage(List.of(), null);

            List<WishItem> items = repository.findItems(c, list.id(), afterId, limit + 1);
            if (items.size() <= limit) return new ItemsPage(items, null);
            List<WishItem> page = items.subList(0, limit);
            return new ItemsPage(page, String.valueOf(page.getLast().id()));
        });
    }

    public WishItem addItem(long user, long catalogItemId, String note, int priority) throws SQLException {
        String cleanNote = clean(note, 0, 500, "note");
        checkPriority(priority);
        return Database.transaction(c -> {
            WishList list = activeList(c, user);
            CatalogSnapshot snapshot = repository.findActiveCatalogItem(c, catalogItemId)
                    .orElseThrow(() -> new ApiException(404, "NOT_FOUND", "That catalog item does not exist."));
            long id = repository.insertItem(c, list.id(), catalogItemId, snapshot, cleanNote, priority);
            return repository.findItem(c, id, false).orElseThrow();
        });
    }

    /** note and priority are both optional: whichever is null keeps its current value. */
    public WishItem updateItem(long user, long itemId, String note, Integer priority) throws SQLException {
        String cleanNote = note == null ? null : clean(note, 0, 500, "note");
        if (priority != null) checkPriority(priority);
        return Database.transaction(c -> {
            WishItem item = ownItem(c, user, itemId);
            if (!item.status().equals("ACTIVE")) {
                throw new ApiException(409, "WISH_LOCKED", "A completed gift cannot be edited.");
            }
            repository.updateItem(c, itemId, cleanNote == null ? item.note() : cleanNote, priority == null ? item.priority() : priority);
            return repository.findItem(c, itemId, false).orElseThrow();
        });
    }

    public void removeItem(long user, long itemId) throws SQLException {
        Database.transaction(c -> {
            WishItem item = ownItem(c, user, itemId);
            if (!item.status().equals("ACTIVE") || repository.hasContributionsOrCompletion(c, itemId)) {
                throw new ApiException(409, "WISH_LOCKED", "A gift with contributions cannot be removed.");
            }
            repository.removeItem(c, itemId);
            return null;
        });
    }

    // ---------- Helpers ----------

    private WishList activeList(Connection c, long user) throws SQLException {
        return repository.findList(c, user).filter(l -> l.status().equals("ACTIVE"))
                .orElseThrow(() -> new ApiException(404, "NOT_FOUND", "You do not have a wish list."));
    }

    /** Locks the row, then checks the owner. Someone else's item looks exactly like a missing one. */
    private WishItem ownItem(Connection c, long user, long itemId) throws SQLException {
        return repository.findItem(c, itemId, true)
                .filter(item -> item.ownerId().equals(String.valueOf(user)))
                .orElseThrow(() -> new ApiException(404, "NOT_FOUND", "Wish item not found."));
    }

    private static void checkPriority(int priority) {
        if (priority < 0 || priority > 5) {
            throw new ApiException(400, "VALIDATION_ERROR", "priority must be from 0 to 5.");
        }
    }

    private static String clean(String value, int min, int max, String field) {
        String trimmed = value.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        if (length < min || length > max) {
            throw new ApiException(400, "VALIDATION_ERROR", field + " must be " + min + " to " + max + " characters.");
        }
        return trimmed;
    }

    public static BigDecimal remaining(WishItem item) {
        return item.target().subtract(item.funded()).max(BigDecimal.ZERO);
    }
}
