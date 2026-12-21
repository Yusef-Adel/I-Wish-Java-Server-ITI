package iti.iwish.server.common.database;

import iti.iwish.server.ServerApplication;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.sql.*;
import java.util.UUID;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "IWISH_DB_INTEGRATION", matches = "true")
class DatabaseIntegrationTest {
    @Test void realHttpReadinessQueriesInstalledSchema() throws Exception {
        var server = ServerApplication.createServer(new InetSocketAddress("127.0.0.1", 0));
        server.start();
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"
                    + server.getAddress().getPort() + "/api/ready")).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode(), response.body());
            assertEquals(1, JsonParser.parseString(response.body()).getAsJsonObject().get("schemaVersion").getAsInt());
        } finally { ServerApplication.stopServer(server); }
    }

    @Test void schemaRejectsInvalidRelationshipsAmountsAndDuplicateEvents() throws Exception {
        try (var db = Database.openConnection()) {
            db.setAutoCommit(false);
            try {
                long a = user(db), b = user(db);
                long list = insert(db, "INSERT INTO wishlists(owner_id) VALUES (?)", a);
                long catalog = insert(db, "INSERT INTO catalog_items(name,price) VALUES ('integration item',10.00)");
                long wish = insert(db, "INSERT INTO wish_items(wishlist_id,catalog_item_id,target_amount) VALUES (?,?,10.00)", list,catalog);
                insert(db, "INSERT INTO friendships(user_low_id,user_high_id,requested_by) VALUES (?,?,?)", a,b,a);
                rejects(db, "INSERT INTO friendships(user_low_id,user_high_id,requested_by) VALUES (?,?,?)", a,b,b);
                rejects(db, "INSERT INTO friendships(user_low_id,user_high_id,requested_by) VALUES (?,?,?)", a,a,a);
                rejects(db, "INSERT INTO catalog_items(name,price) VALUES ('bad amount',-1.00)");
                rejects(db, "INSERT INTO wish_items(wishlist_id,catalog_item_id,target_amount) VALUES (?,?,0)",list,catalog);
                rejects(db, "INSERT INTO wish_items(wishlist_id,catalog_item_id,target_amount) VALUES (?,?,1)",-1,catalog);
                long request = insert(db, "INSERT INTO contribution_requests(contributor_id,idempotency_key,request_hash) VALUES (?,'test',UNHEX(SHA2('body',256)))", b);
                rejects(db, "INSERT INTO contribution_requests(contributor_id,idempotency_key,request_hash) VALUES (?,'test',UNHEX(SHA2('body',256)))", b);
                rejects(db, "INSERT INTO contributions(request_id,wish_item_id,amount) VALUES (?,?,-1)", request,wish);
                insert(db, "INSERT INTO contributions(request_id,wish_item_id,amount) VALUES (?,?,10.00)", request,wish);
                rejects(db, "INSERT INTO contributions(request_id,wish_item_id,amount) VALUES (?,?,1.00)", request,wish);
                long gift = insert(db, "INSERT INTO gift_completions(wish_item_id,trigger_request_id) VALUES (?,?)",wish,request);
                rejects(db, "INSERT INTO gift_completions(wish_item_id,trigger_request_id) VALUES (?,?)",wish,request);
                insert(db, "INSERT INTO notifications(recipient_id,completion_id,kind) VALUES (?,?,'GIFT_RECEIVED')",a,gift);
                rejects(db, "INSERT INTO notifications(recipient_id,completion_id,kind) VALUES (?,?,'GIFT_RECEIVED')",a,gift);
                long chat = insert(db, "INSERT INTO conversations(kind,wish_item_id) VALUES ('SECRET',?)",wish);
                rejects(db, "INSERT INTO conversations(kind,wish_item_id) VALUES ('SECRET',?)",wish);
                rejects(db, "INSERT INTO conversations(kind) VALUES ('SECRET')");
                rejects(db, "INSERT INTO messages(conversation_id,sender_id,client_message_id,body) VALUES (?,?,'x','hello')",chat,b);
                insert(db, "INSERT INTO conversation_members(conversation_id,user_id) VALUES (?,?)",chat,b);
                insert(db, "INSERT INTO messages(conversation_id,sender_id,client_message_id,body) VALUES (?,?,'x','hello')",chat,b);
                rejects(db, "INSERT INTO messages(conversation_id,sender_id,client_message_id,body) VALUES (?,?,'x','hello')",chat,b);
                rejects(db, "INSERT INTO messages(conversation_id,sender_id,client_message_id,body) VALUES (?,?,'y','   ')",chat,b);
                try (var q = db.prepareStatement("SELECT SUM(amount) FROM contributions WHERE wish_item_id=?")) {
                    q.setLong(1,wish);
                    try (var result = q.executeQuery()) {
                        assertTrue(result.next());
                        assertEquals("10.00",result.getBigDecimal(1).toPlainString());
                    }
                }
            } finally { db.rollback(); }
        }
    }

    @Test void commitsSuccessAndRollsBackSqlAndRuntimeFailures() throws Exception {
        String name = "tx-" + UUID.randomUUID();
        try {
            Database.transaction(db -> { insertNamed(db,name); return null; });
            assertEquals(1, count(name));
            assertThrows(SQLException.class, () -> Database.transaction(db -> {
                insertNamed(db,name+"-sql"); throw new SQLException("test failure");
            }));
            assertEquals(0,count(name+"-sql"));
            assertThrows(IllegalStateException.class, () -> Database.transaction(db -> {
                insertNamed(db,name+"-runtime"); throw new IllegalStateException("test failure");
            }));
            assertEquals(0,count(name+"-runtime"));
        } finally {
            try (var db=Database.openConnection(); var q=db.prepareStatement("DELETE FROM catalog_items WHERE name IN (?,?,?)")) {
                q.setString(1,name); q.setString(2,name+"-sql"); q.setString(3,name+"-runtime"); q.executeUpdate();
            }
        }
    }
    private static long user(Connection db) throws SQLException {
        String suffix=UUID.randomUUID().toString().replace("-", "").substring(0,20);
        try (var q=db.prepareStatement("INSERT INTO users(username,email,display_name,password_hash,birth_date) VALUES (?,?,?,?,'2000-02-29')",Statement.RETURN_GENERATED_KEYS)) {
            q.setString(1,"test_"+suffix); q.setString(2,suffix+"@example.test");
            q.setString(3,"Fictional test"); q.setString(4,"NOT_A_USABLE_LOGIN_HASH"); q.executeUpdate();
            try (var keys=q.getGeneratedKeys()) { keys.next(); return keys.getLong(1); }
        }
    }
    private static void insertNamed(Connection db,String name) throws SQLException {
        try(var q=db.prepareStatement("INSERT INTO catalog_items(name,price) VALUES (?,1.00)")) { q.setString(1,name); q.executeUpdate(); }
    }
    private static int count(String name) throws SQLException {
        try(var db=Database.openConnection();var q=db.prepareStatement("SELECT COUNT(*) FROM catalog_items WHERE name=?")) {
            q.setString(1,name); try(var rows=q.executeQuery()) { rows.next();return rows.getInt(1); }
        }
    }
    private static long insert(Connection db,String sql,long... values) throws SQLException {
        try(var q=db.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS)) {
            for(int i=0;i<values.length;i++) q.setLong(i+1,values[i]);
            q.executeUpdate(); try(var keys=q.getGeneratedKeys()) { return keys.next()?keys.getLong(1):0; }
        }
    }
    private static void rejects(Connection db,String sql,long... values) {
        assertThrows(SQLException.class,()->insert(db,sql,values),sql);
    }
}
