package iti.iwish.server.features.accounts;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.Router;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="IWISH_DB_INTEGRATION",matches="true")
class AccountsIntegrationTest {
    private HttpServer server;
    private HttpClient client;
    private ExecutorService executor;
    private URI origin;
    private String username;
    private final List<Long> users=Collections.synchronizedList(new ArrayList<>());
    private static final String PASSWORD="  A real test password 42!  ";

    @BeforeEach void start() throws Exception {
        username="test_"+UUID.randomUUID().toString().replace("-","").substring(0,18);
        Router router=new Router();new AccountsController(new AccountsService()).registerRoutes(router);
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        executor=Executors.newVirtualThreadPerTaskExecutor();server.setExecutor(executor);
        server.createContext("/",router);server.start();
        origin=URI.create("http://127.0.0.1:"+server.getAddress().getPort());client=HttpClient.newHttpClient();
    }
    @AfterEach void stop() throws Exception {
        client.shutdownNow();server.stop(0);executor.shutdownNow();
        try(var db=Database.openConnection()) {
            for(long id:users) {
                try(var q=db.prepareStatement("DELETE FROM wishlists WHERE owner_id=?")){q.setLong(1,id);q.executeUpdate();}
                try(var q=db.prepareStatement("DELETE FROM users WHERE id=?")){q.setLong(1,id);q.executeUpdate();}
            }
        }
    }

    @Test void registrationLoginLookupLogoutAndHashedStorageWorkOverRealHttpMysql() throws Exception {
        var registered=register("  "+username.toUpperCase(Locale.ROOT)+"  ",username.toUpperCase(Locale.ROOT)+"@EXAMPLE.TEST");
        assertEquals(201,registered.statusCode(),registered.body());
        var account=json(registered);long id=Long.parseLong(account.get("id").getAsString());
        assertEquals(username,account.get("username").getAsString());assertEquals(username+"@example.test",account.get("email").getAsString());
        assertEquals("سارة",account.get("displayName").getAsString());assertFalse(registered.body().contains("password"));
        assertFalse(registered.body().contains("birthDate"));assertFalse(registered.body().contains("birth_date"));
        try(var db=Database.openConnection();var query=db.prepareStatement("SELECT password_hash,birth_date,(SELECT COUNT(*) FROM wishlists WHERE owner_id=users.id) AS lists FROM users WHERE id=?")) {
            query.setLong(1,id);try(var rows=query.executeQuery()){
                assertTrue(rows.next());assertTrue(rows.getString(1).startsWith("pbkdf2-sha256$600000$"));
                assertNotEquals(PASSWORD,rows.getString(1));assertEquals(LocalDate.of(2000,2,29),rows.getDate(2).toLocalDate());assertEquals(0,rows.getInt(3));
            }
        }
        var login=login(username.toUpperCase(Locale.ROOT),PASSWORD);assertEquals(201,login.statusCode(),login.body());
        String token=json(login).get("token").getAsString();assertEquals(43,token.length());
        try(var db=Database.openConnection();var query=db.prepareStatement("SELECT token_hash,TIMESTAMPDIFF(HOUR,created_at,expires_at) FROM sessions WHERE user_id=?")) {
            query.setLong(1,id);try(var rows=query.executeQuery()){
                assertTrue(rows.next());assertArrayEquals(SessionService.hashToken(token),rows.getBytes(1));assertTrue(rows.getInt(2)>=23);
            }
        }
        var me=request("GET","/api/me",null,token);assertEquals(200,me.statusCode());assertEquals(username,json(me).get("username").getAsString());
        assertFalse(me.body().contains("birthDate"));assertFalse(login.body().contains("birthDate"));
        var directory=request("GET","/api/users?username="+username,null,token);assertEquals(200,directory.statusCode());
        assertEquals(1,json(directory).getAsJsonArray("items").size());assertFalse(directory.body().contains("email"));assertFalse(directory.body().contains("password"));assertFalse(directory.body().contains("birthDate"));
        var logout=request("DELETE","/api/session",null,token);assertEquals(204,logout.statusCode());assertEquals("",logout.body());
        assertEquals(401,request("GET","/api/me",null,token).statusCode());
    }

    @Test void legacyNullBirthDateCanStillLoginAndReadProtectedAccount() throws Exception {
        var registered=register(username,username+"@example.test");
        assertEquals(201,registered.statusCode(),registered.body());
        long id=Long.parseLong(json(registered).get("id").getAsString());
        try(var db=Database.openConnection();var query=db.prepareStatement("UPDATE users SET birth_date=NULL WHERE id=?")) {
            query.setLong(1,id);assertEquals(1,query.executeUpdate());
        }
        var login=login(username,PASSWORD);assertEquals(201,login.statusCode(),login.body());
        String token=json(login).get("token").getAsString();
        var me=request("GET","/api/me",null,token);assertEquals(200,me.statusCode(),me.body());
        assertEquals(username,json(me).get("username").getAsString());
        assertFalse(me.body().contains("birthDate"));
    }

    @Test void duplicateRacesHaveOneAccountAndLoginErrorsAreGeneric() throws Exception {
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var first=pool.submit(()->register(username,username+"@example.test"));
            var second=pool.submit(()->register(username.toUpperCase(Locale.ROOT),username+"@example.test"));
            Set<Integer> statuses=Set.of(first.get(10,TimeUnit.SECONDS).statusCode(),second.get(10,TimeUnit.SECONDS).statusCode());
            assertEquals(Set.of(201,409),statuses);
        }
        var duplicateEmail=register(username+"x",username.toUpperCase(Locale.ROOT)+"@EXAMPLE.TEST");
        assertEquals(409,duplicateEmail.statusCode());assertTrue(duplicateEmail.body().contains("EMAIL_TAKEN"));
        var wrong=login(username,"wrong-password-123");var missing=login(username+"x","wrong-password-123");var malformed=login("bad name","short");
        assertEquals(401,wrong.statusCode());assertEquals(wrong.body(),missing.body());assertEquals(wrong.body(),malformed.body());
        try(var db=Database.openConnection();var q=db.prepareStatement("SELECT COUNT(*) FROM users WHERE username=?")){
            q.setString(1,username+"x");try(var rows=q.executeQuery()){rows.next();assertEquals(0,rows.getInt(1));}
        }
    }

    @Test void expiredUnknownAndCallerSuppliedIdentityCannotAuthorizeRequests() throws Exception {
        assertEquals(201,register(username,username+"@example.test").statusCode());
        String token=json(login(username,PASSWORD)).get("token").getAsString();
        try(var db=Database.openConnection();var query=db.prepareStatement("UPDATE sessions SET created_at=DATE_SUB(CURRENT_TIMESTAMP(6),INTERVAL 2 HOUR),expires_at=DATE_SUB(CURRENT_TIMESTAMP(6),INTERVAL 1 HOUR) WHERE token_hash=?")){
            query.setBytes(1,SessionService.hashToken(token));assertEquals(1,query.executeUpdate());
        }
        var expired=request("GET","/api/me",null,token);assertEquals(401,expired.statusCode());assertEquals("Bearer",expired.headers().firstValue("WWW-Authenticate").orElseThrow());
        assertEquals(401,request("GET","/api/me",null,"a".repeat(43)).statusCode());
        var forged=HttpRequest.newBuilder(origin.resolve("/api/me")).header("X-User-Id",users.getFirst().toString()).build();
        assertEquals(401,client.send(forged,HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    private HttpResponse<String> register(String name,String email) throws Exception {
        var body=new JsonObject();body.addProperty("username",name);body.addProperty("email",email);body.addProperty("displayName","  سارة  ");body.addProperty("password",PASSWORD);body.addProperty("birthDate","2000-02-29");
        var response=request("POST","/api/accounts",body.toString(),null);
        if(response.statusCode()==201)users.add(Long.parseLong(json(response).get("id").getAsString()));return response;
    }
    private HttpResponse<String> login(String name,String password) throws Exception {
        var body=new JsonObject();body.addProperty("username",name);body.addProperty("password",password);return request("POST","/api/sessions",body.toString(),null);
    }
    private HttpResponse<String> request(String method,String path,String body,String token) throws Exception {
        var req=HttpRequest.newBuilder(origin.resolve(path)).timeout(java.time.Duration.ofSeconds(10));
        if(token!=null)req.header("Authorization","Bearer "+token);if(body!=null)req.header("Content-Type","application/json");
        return client.send(req.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
    }
    private static JsonObject json(HttpResponse<String> response){return JsonParser.parseString(response.body()).getAsJsonObject();}
}
