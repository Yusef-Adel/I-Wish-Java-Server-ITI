package iti.iwish.server.common.database;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;

class DatabaseTest {
    @Test
    void requiresServerCredentialsBeforeOpeningAConnection() {
        assumeTrue(System.getenv("IWISH_DB_USER") == null || System.getenv("IWISH_DB_PASSWORD") == null);
        SQLException error = assertThrows(SQLException.class, Database::openConnection);
        assertTrue(error.getMessage().contains("IWISH_DB_USER"));
    }
}
