package iti.iwish.server.features.gifts;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.Router;
import iti.iwish.server.features.notifications.NotificationsController;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="IWISH_DB_INTEGRATION",matches="true")
class GiftsIntegrationTest {
    @TempDir Path directory;
    @Test void realAuthInboxRevealValidatedUploadRaceAndPrivateMedia()throws Exception {
        var f=fixture();var tokens=new ArrayList<String>();
        for(long user:f.users)tokens.add(SessionService.issue(user).token());
        var router=new Router();new NotificationsController().registerRoutes(router);
        new GiftsController(new GiftsService(new GiftsRepository(),directory)).registerRoutes(router);
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());server.createContext("/",router);server.start();
        URI base=URI.create("http://127.0.0.1:"+server.getAddress().getPort());
        byte[] mp4=getClass().getResourceAsStream("greeting.mp4").readAllBytes();
        try(var http=HttpClient.newHttpClient()) {
            assertEquals(401,request(http,base,"GET","/api/notifications",null,null,null).statusCode());
            var inbox=request(http,base,"GET","/api/notifications?limit=1",tokens.get(0),null,null);
            var page=JsonParser.parseString(inbox.body()).getAsJsonObject();
            assertEquals(1,page.getAsJsonArray("items").size());assertFalse(page.get("nextAfterId").isJsonNull());
            assertEquals(1,JsonParser.parseString(request(http,base,"GET","/api/notifications?afterId="+page.get("nextAfterId").getAsString(),tokens.get(0),null,null).body()).getAsJsonObject().getAsJsonArray("items").size());
            assertEquals(400,request(http,base,"GET","/api/notifications?limit=0",tokens.get(0),null,null).statusCode());
            assertEquals(400,request(http,base,"GET","/api/notifications?limit=1&limit=2",tokens.get(0),null,null).statusCode());
            assertEquals(404,request(http,base,"PUT","/api/notifications/"+f.notices[0]+"/read",tokens.get(3),"application/json","{}".getBytes()).statusCode());
            for(int n=0;n<2;n++)assertEquals(204,request(http,base,"PUT","/api/notifications/"+f.notices[0]+"/read",tokens.get(0),"application/json","{}".getBytes()).statusCode());
            String gift="/api/gifts/"+f.gifts[0];
            var reveal=JsonParser.parseString(request(http,base,"GET",gift,tokens.get(0),null,null).body()).getAsJsonObject();
            assertEquals("PENDING",reveal.get("videoStatus").getAsString());assertEquals(2,reveal.getAsJsonArray("contributors").size());assertFalse(reveal.get("canUploadVideo").getAsBoolean());
            assertEquals(404,request(http,base,"GET",gift,tokens.get(3),null,null).statusCode());
            assertEquals(403,request(http,base,"PUT",gift+"/video",tokens.get(0),"video/mp4",mp4).statusCode());
            assertEquals(400,request(http,base,"PUT",gift+"/video",tokens.get(1),"video/mp4",new byte[40]).statusCode());
            assertEquals(413,request(http,base,"PUT",gift+"/video",tokens.get(1),"video/mp4",new byte[(int)GiftsService.MAX_VIDEO_BYTES+1]).statusCode());
            var chunked=http.send(HttpRequest.newBuilder(base.resolve(gift+"/video"))
                    .header("Authorization","Bearer "+tokens.get(1)).header("Content-Type","video/mp4")
                    .PUT(HttpRequest.BodyPublishers.ofInputStream(()->new java.io.ByteArrayInputStream(new byte[(int)GiftsService.MAX_VIDEO_BYTES+1])))
                    .build(),HttpResponse.BodyHandlers.ofString());
            assertEquals(413,chunked.statusCode());
            try(var files=Files.list(directory)){assertEquals(0,files.count());}
            var orphan=directory.resolve("a".repeat(32)+".mp4");Files.write(orphan,mp4);Files.setLastModifiedTime(orphan,FileTime.from(Instant.now().minusSeconds(172800)));Files.writeString(directory.resolve("keep.txt"),"not managed media");
            var upload=request(http,base,"PUT",gift+"/video",tokens.get(1),"video/mp4",mp4);assertEquals(200,upload.statusCode(),upload.body());assertFalse(Files.exists(orphan));assertTrue(Files.exists(directory.resolve("keep.txt")));
            var ready=JsonParser.parseString(upload.body()).getAsJsonObject();assertEquals("READY",ready.get("videoStatus").getAsString());
            String media=ready.getAsJsonObject("video").get("url").getAsString();
            var bytes=http.send(HttpRequest.newBuilder(base.resolve(media)).header("Authorization","Bearer "+tokens.get(0)).build(),HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200,bytes.statusCode());assertArrayEquals(mp4,bytes.body());
            assertEquals(404,request(http,base,"GET",media,tokens.get(3),null,null).statusCode());
            assertEquals(409,request(http,base,"PUT",gift+"/video",tokens.get(2),"video/mp4",mp4).statusCode());
            var futures=new ArrayList<CompletableFuture<HttpResponse<String>>>();
            for(int actor:List.of(1,2))futures.add(http.sendAsync(HttpRequest.newBuilder(base.resolve("/api/gifts/"+f.gifts[1]+"/video"))
                    .header("Authorization","Bearer "+tokens.get(actor)).header("Content-Type","video/mp4")
                    .PUT(HttpRequest.BodyPublishers.ofByteArray(mp4)).build(),HttpResponse.BodyHandlers.ofString()));
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get(20,TimeUnit.SECONDS);
            assertEquals(List.of(200,409),futures.stream().map(x->x.join().statusCode()).sorted().toList());
            try(var files=Files.list(directory)){assertEquals(2,files.filter(p->p.toString().endsWith(".mp4")).count());}
        } finally {
            server.stop(0);((ExecutorService)server.getExecutor()).shutdownNow();cleanup(f);
        }
    }
    private HttpResponse<String> request(HttpClient http,URI base,String method,String path,String token,String type,byte[] body)throws Exception {
        var q=HttpRequest.newBuilder(base.resolve(path));if(token!=null)q.header("Authorization","Bearer "+token);if(type!=null)q.header("Content-Type",type);
        return http.send(q.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofByteArray(body)).build(),HttpResponse.BodyHandlers.ofString());
    }
    private record Fixture(long[] users,long list,long catalog,long[] wishes,long[] requests,long[] gifts,long[] notices) {}
    private Fixture fixture()throws SQLException {
        return Database.transaction(db->{
            long[] users=new long[4];String unique=UUID.randomUUID().toString().replace("-","").substring(0,16);
            for(int i=0;i<4;i++)users[i]=insert(db,"INSERT INTO users(username,email,display_name,password_hash,birth_date) VALUES (?,?,?,'NOT_A_USABLE_LOGIN_HASH','2000-02-29')","gf"+i+unique,"gf"+i+unique+"@example.test","Fictional Friend "+i);
            long list=insert(db,"INSERT INTO wishlists(owner_id) VALUES (?)",users[0]),catalog=insert(db,"INSERT INTO catalog_items(name,price) VALUES ('Fictional gift video test',10.00)");
            long[] wishes=new long[2],gifts=new long[2],notices=new long[2],requests=new long[4];
            for(int i=0;i<2;i++) {
                wishes[i]=insert(db,"INSERT INTO wish_items(wishlist_id,catalog_item_id,target_amount,status) VALUES (?,?,10.00,'FUNDED')",list,catalog);
                for(int n=0;n<2;n++) {
                    requests[i*2+n]=insert(db,"INSERT INTO contribution_requests(contributor_id,idempotency_key,request_hash) VALUES (?,?,UNHEX(SHA2('fixture',256)))",users[n+1],unique+"-"+i+"-"+n);
                    insert(db,"INSERT INTO contributions(request_id,wish_item_id,amount) VALUES (?,?,5.00)",requests[i*2+n],wishes[i]);
                }
                gifts[i]=insert(db,"INSERT INTO gift_completions(wish_item_id,trigger_request_id) VALUES (?,?)",wishes[i],requests[i*2+1]);
                notices[i]=insert(db,"INSERT INTO notifications(recipient_id,completion_id,kind) VALUES (?,?,'GIFT_RECEIVED')",users[0],gifts[i]);
            }
            return new Fixture(users,list,catalog,wishes,requests,gifts,notices);
        });
    }
    private void cleanup(Fixture f)throws SQLException {
        Database.transaction(db->{
            for(long gift:f.gifts) {
                exec(db,"DELETE FROM notifications WHERE completion_id=?",gift);
                exec(db,"DELETE FROM gift_completions WHERE id=?",gift);
            }
            for(long user:f.users)exec(db,"DELETE FROM media_assets WHERE uploaded_by=?",user);
            for(long wish:f.wishes){exec(db,"DELETE FROM contributions WHERE wish_item_id=?",wish);exec(db,"DELETE FROM wish_items WHERE id=?",wish);}
            for(long request:f.requests)exec(db,"DELETE FROM contribution_requests WHERE id=?",request);
            exec(db,"DELETE FROM wishlists WHERE id=?",f.list);exec(db,"DELETE FROM catalog_items WHERE id=?",f.catalog);
            for(long user:f.users)exec(db,"DELETE FROM users WHERE id=?",user);
            return null;
        });
    }
    private static long insert(Connection db,String sql,Object... values)throws SQLException {
        try(var q=db.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS)){for(int i=0;i<values.length;i++)q.setObject(i+1,values[i]);q.executeUpdate();try(var keys=q.getGeneratedKeys()){keys.next();return keys.getLong(1);}}
    }
    private static void exec(Connection db,String sql,long id)throws SQLException {try(var q=db.prepareStatement(sql)){q.setLong(1,id);q.executeUpdate();}}
}
