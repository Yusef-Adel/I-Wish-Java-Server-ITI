package iti.iwish.server.features.chat.logic;

import iti.iwish.server.common.database.Database;
import java.sql.SQLException;

/**
 * Two identical requests at the same moment (a double tap, or a retry after a timeout) can both try to
 * insert the same UNIQUE row. The database keeps one; the other fails with a duplicate key.
 * We then run the work once more in a new transaction, which now finds the saved row and returns it.
 */
final class DuplicateSafe {

    private static final int MYSQL_DUPLICATE_KEY = 1062;

    private DuplicateSafe() {}

    static <T> T transaction(Database.Work<T> work) throws SQLException {
        try {
            return Database.transaction(work);
        } catch (SQLException error) {
            if (error.getErrorCode() != MYSQL_DUPLICATE_KEY) throw error;
            return Database.transaction(work);
        }
    }
}
