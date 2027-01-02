package com.housekeeper.inventory;

import static org.junit.jupiter.api.Assertions.*;

import com.housekeeper.services.PluginEvent;
import com.housekeeper.services.ServerPlugin;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import java.net.URI;
import java.net.http.*;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "HK_VECTOR_URL=",
    "spring.datasource.url=jdbc:h2:mem:inventory;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "HK_INITIAL_ADMIN_PASSWORD=Admin#123", "USER_ADMIN_TOKEN=test-admin", "spring.sql.init.mode=always"
})
@Import(InventoryTest.PluginFixtures.class)
class InventoryTest {
    @org.junit.jupiter.api.io.TempDir static java.nio.file.Path uploads;
    @org.springframework.test.context.DynamicPropertySource
    static void storage(org.springframework.test.context.DynamicPropertyRegistry config) {
        config.add("HK_UPLOAD_DIR",()->uploads.toString());
    }
    @org.springframework.beans.factory.annotation.Autowired com.housekeeper.services.AvatarMigration migration;

    @TestConfiguration
    static class PluginFixtures {
        @Bean
        @Order(1)
        ServerPlugin failingPlugin() {
            return new ServerPlugin() {
                public String id() { return "failing"; }
                public String version() { return "1"; }
                public java.util.Set<PluginEvent.Topic> topics() { return java.util.Set.of(PluginEvent.Topic.STOCK); }
                public void handle(PluginEvent event) { throw new IllegalStateException("Test failure"); }
            };
        }
    }

    private JsonNode activity() throws Exception {
        for (var plugin:request("GET","plugins","",200))
            if ("activity".equals(plugin.path("id").asString())) return plugin;
        throw new AssertionError("Missing activity plugin");
    }

    @Value("${local.server.port}") int port;
    private final HttpClient client = HttpClient.newBuilder().cookieHandler(new java.net.CookieManager(null, java.net.CookiePolicy.ACCEPT_ALL)).build();
    private final ObjectMapper json = new ObjectMapper();

    private JsonNode request(String method, String path, String body, int status) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/" + path))
            .header("Accept", "application/json").header("Content-Type", "application/json");
        if (path.startsWith("users")) builder.header("Authorization", "Bearer test-admin");
        var response = client.send(builder.method(method, HttpRequest.BodyPublishers.ofString(body)).build(),
            HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), method + " " + path + " " + response.body());
        return json.readTree(response.body());
    }

    private static final String admin = "{\"username\":\"admin\",\"password\":\"Admin#123\"}";

    @BeforeEach void signIn(TestInfo info) throws Exception {
        if (!info.getTestMethod().orElseThrow().getName().equals("isolation"))
            request("POST","auth/login",admin,200);
    }

    @org.springframework.beans.factory.annotation.Autowired com.housekeeper.services.UserService users;

    @Test void personalProfile() throws Exception {
        String login="{\"username\":\"profile-owner\",\"password\":\"Test-pass1\"}";
        long owner=request("POST","auth/register",login,201).path("id").asLong();
        var initial=request("GET","profile","",200);
        assertEquals(0,initial.path("version").asLong());
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(8,8,1),"jpeg",bytes);
        String avatar="data:image/jpeg;base64,"+java.util.Base64.getEncoder().encodeToString(bytes.toByteArray());
        String body="""
                {"nickname":"  小陈  ","avatar":"%s","interests":[" 咖啡 ","Java","java"],"version":0,"role":"ADMIN"}
                """.formatted(avatar);
        request("PUT","profile",body.replace(avatar,"https://example.com/a.png"),400);
        request("PUT","profile",body.replace(avatar,"data:image/jpeg;base64,YWJj"),400);
        request("PUT","profile",body.replace("小陈","x".repeat(33)),400);
        request("PUT","profile",body.replace("Java"," "),400);
        var saved=request("PUT","profile",body,200);
        assertEquals("小陈",saved.path("nickname").asString());
        assertEquals(2,saved.path("interests").size());
        String url=saved.path("avatar").asString();
        assertTrue(url.matches("/api/files/avatars/[a-f0-9-]{36}[.]jpg"));
        var key=db.queryForObject("SELECT avatar FROM user_profiles WHERE user_id=?",String.class,owner);
        assertEquals("/api/files/"+key,url);
        var image=HttpRequest.newBuilder(URI.create("http://localhost:"+port+url)).GET().build();
        assertArrayEquals(bytes.toByteArray(),client.send(image,HttpResponse.BodyHandlers.ofByteArray()).body());
        assertEquals(401,HttpClient.newHttpClient().send(image,HttpResponse.BodyHandlers.discarding()).statusCode());
        var forwarded=HttpRequest.newBuilder(image.uri()).header("X-HK-File-Proxy","nginx").GET().build();
        assertEquals("/_private/"+key,client.send(forwarded,HttpResponse.BodyHandlers.discarding())
                .headers().firstValue("X-Accel-Redirect").orElseThrow());
        request("PUT","profile",body,409);
        assertEquals("USER",request("GET","auth/me","",200).path("role").asString());
        request("POST","auth/login",admin,200);
        assertEquals(initial,request("GET","profile","",200));
        assertEquals(404,client.send(image,HttpResponse.BodyHandlers.discarding()).statusCode());
        request("PUT","profile",body.replace(avatar,url),400);
        users.assignRole(0,owner,"MEMBER");
        request("POST","auth/login",login,200);
        assertEquals(saved,request("GET","profile","",200));
        String clear="{\"nickname\":\"\",\"avatar\":null,\"interests\":[],\"version\":1}";
        request("PUT","profile",clear,200);
        request("PUT","profile",clear,409);
        assertTrue(request("GET","profile","",200).path("avatar").isNull());
        assertFalse(java.nio.file.Files.exists(uploads.resolve(key)));
        assertEquals(404,client.send(image,HttpResponse.BodyHandlers.discarding()).statusCode());
    }

    @Test void migrateAvatarAndCleanup() throws Exception {
        // Simulate the previous schema in the isolated test database.
        db.execute("ALTER TABLE user_profiles MODIFY COLUMN avatar MEDIUMTEXT");
        long owner=request("POST","auth/register","""
                {"username":"legacy-avatar","password":"Test-pass1"}
                """,201).path("id").asLong();
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(16,16,1),"jpeg",bytes);
        String legacy="data:image/jpeg;base64,"+java.util.Base64.getEncoder().encodeToString(bytes.toByteArray());
        db.update("INSERT INTO user_profiles(user_id,nickname,avatar,interests,version) VALUES(?,?,?,'[]',4)",
                owner,"Example",legacy);
        migration.run(null);
        var profile=request("GET","profile","",200);
        assertEquals(5,profile.path("version").asLong());
        String key=db.queryForObject("SELECT avatar FROM user_profiles WHERE user_id=?",String.class,owner);
        assertTrue(key.startsWith("avatars/"));
        assertArrayEquals(bytes.toByteArray(),java.nio.file.Files.readAllBytes(uploads.resolve(key)));
        migration.run(null);
        assertEquals(profile,request("GET","profile","",200));
        var next=request("PUT","profile",profile.toString().replace("Example","Changed"),200);
        assertEquals(profile.path("avatar"),next.path("avatar"));
        users.delete(owner);
        assertFalse(java.nio.file.Files.exists(uploads.resolve(key)));
    }

    @Test void roleChangesApplyToLiveSession() throws Exception {
        var user=request("POST","auth/register","""
            {"username":"role-matrix","password":"Test-pass1","role":"ADMIN"}
            """,201);
        long id=user.path("id").asLong();
        assertEquals("USER",user.path("role").asString());
        for(String path:java.util.List.of("items","rooms","floor-plans","inventory/export","floor-plans/export"))
            request("GET",path,"",200);
        for(String path:java.util.List.of("assistant/settings","assistant/memories?provider=custom",
                "assistant/sessions?provider=custom","assistant/presets?provider=custom","plugins","reminders",
                "admin/users","admin/performance")) request("GET",path,"",403);
        request("POST","assistant/chat","{}",403);
        request("PUT","assistant/settings","{}",403);
        request("POST","assistant/sessions","{}",403);
        request("POST","reminders","{}",403);
        request("PUT","plugins/activity","{}",403);
        users.assignRole(0,id,"MEMBER");
        request("GET","assistant/settings","",200);
        var session=request("POST","assistant/sessions","{\"provider\":\"custom\"}",201);
        String path="assistant/sessions/"+session.path("id").asString();
        request("GET",path,"",200);
        request("GET","reminders","",200);
        request("GET","plugins","",200);
        request("PUT","admin/users/"+id+"/role","{\"role\":\"ADMIN\"}",403);
        request("GET","admin/performance","",403);
        users.assignRole(0,id,"USER");
        request("GET",path,"",403);
        request("DELETE",path,"",403);
        request("GET","items","",200);
        users.assignRole(0,id,"ADMIN");
        request("GET",path,"",200);
        request("GET","plugins","",200);
        request("GET","admin/users","",200);
        request("GET","admin/performance","",200);
    }

    @Test void adjustmentsAndReminders() throws Exception {
        String login="{\"username\":\"adjust-test\",\"password\":\"Test-pass1\"}";
        users.assignRole(0,request("POST","auth/register",login,201).path("id").asLong(),"MEMBER");
        long id=request("POST","items","{\"name\":\"草莓\",\"quantity\":8}",201).path("id").asLong();
        String body="{\"name\":\"草莓\",\"previousQuantity\":8,\"quantity\":5,\"expiresOn\":\"2030-01-10\"}";
        request("POST","items/"+id+"/adjust",body,204);
        request("POST","items/"+id+"/adjust",body,409);
        var row=request("GET","items/"+id,"",200);
        assertEquals(5,row.path("quantity").asInt());
        assertEquals("2030-01-10",row.path("expiresOn").asString());
        request("POST","reminders","{\"content\":\"吃草莓\",\"remindAt\":\"2030-01-09T09:00\"}",204);
        var reminder=request("GET","reminders","",200).get(0);
        assertEquals("吃草莓",reminder.path("content").asString());
        String path="reminders/"+reminder.path("id").asLong();
        request("POST","auth/login",admin,200);
        request("DELETE",path,"",404);
        request("POST","auth/login",login,200);
        request("DELETE",path,"",204);
        assertEquals(0,request("GET","reminders","",200).size());
    }

    @org.springframework.beans.factory.annotation.Autowired org.springframework.transaction.PlatformTransactionManager manager;
    @org.springframework.beans.factory.annotation.Autowired com.housekeeper.services.PluginRegistry registry;

    private JsonNode awaitRuns(String path,int expected) throws Exception {
        long deadline=System.nanoTime()+8_000_000_000L;
        JsonNode result;
        do {
            result=request("GET",path,"",200);
            if(result.size()>=expected) return result;
            Thread.sleep(80);
        } while(System.nanoTime()<deadline);
        fail("Timed out waiting for plugin runs: "+result);
        return result;
    }

    @Test void pluginEvents() throws Exception {
        String login="{\"username\":\"plugin-test\",\"password\":\"Test-pass1\"}";
        long owner=request("POST","auth/register",login,201).path("id").asLong();
        users.assignRole(0,owner,"MEMBER");
        String plugin="plugins/activity", logs=plugin+"/runs";
        String config="{\"enabled\":true,\"topics\":[\"STOCK\"],\"grants\":[\"EVENT_COUNTS\"]}";
        assertFalse(activity().path("enabled").asBoolean());
        String body="{\"name\":\"Tea\"}";
        long a=request("POST","items",body,201).path("id").asLong();
        request("PUT","plugins/unknown",config,404);
        request("PUT",plugin,config.replace("\"STOCK\"",""),400);
        request("PUT","plugins/failing",config.replace("STOCK","ROOMS"),400);
        request("PUT","plugins/failing",config,204);
        request("PUT",plugin,config,204);
        new org.springframework.transaction.support.TransactionTemplate(manager).executeWithoutResult(tx->{
            registry.dispatch(new PluginEvent(owner,PluginEvent.Kind.ITEM_ADDED,42));
            assertEquals(2,db.queryForObject("SELECT COUNT(*) FROM plugin_jobs WHERE owner_id=?",Integer.class,owner));
            tx.setRollbackOnly();
        });
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM plugin_jobs WHERE owner_id=?",Integer.class,owner));
        request("POST","rooms","{\"name\":\"Hall\"}",201);
        assertEquals(0,request("GET",logs,"",200).size());
        long b=request("POST","items",body,201).path("id").asLong();
        request("POST","items/batch-delete","{\"ids\":["+a+",999999]}",404);
        assertEquals(1,awaitRuns(logs,1).size());
        request("POST","items/batch-delete","{\"ids\":["+a+","+b+"]}",204);
        var runs=awaitRuns(logs,2);
        assertEquals(2,runs.size());
        assertEquals("ITEM_REMOVED",runs.get(0).path("kind").asString());
        assertEquals(2,runs.get(0).path("count").asInt());
        assertTrue(runs.get(0).path("succeeded").asBoolean());
        var failures=awaitRuns("plugins/failing/runs",2);
        assertEquals(2,failures.size());
        assertFalse(failures.get(0).path("succeeded").asBoolean());
        assertEquals(0,request("GET","items","",200).size());
        assertEquals(3,activity().at("/totals/STOCK").asInt());
        request("PUT",plugin,config.replace("STOCK","REMINDERS"),204);
        request("POST","reminders","{\"content\":\"Private reminder\"}",204);
        var withReminder=awaitRuns(logs,3);
        assertFalse(withReminder.toString().contains("Private reminder"));
        assertEquals("REMINDER_CREATED",withReminder.get(0).path("kind").asString());
        request("PUT",plugin,config.replace("true","false"),204);
        request("POST","items",body,201);
        assertEquals(3,request("GET",logs,"",200).size());
        users.assignRole(0,request("POST","auth/register",login.replace("plugin-test","plugin-other"),201).path("id").asLong(),"MEMBER");
        assertEquals(0,request("GET",logs,"",200).size());
        request("DELETE",logs,"",204);
        request("POST","auth/login",login,200);
        assertEquals(3,request("GET",logs,"",200).size());
        request("DELETE",logs,"",204);
        assertEquals(0,request("GET",logs,"",200).size());
    }

    @Test void batchDelete() throws Exception {
        String login = "{\"username\":\"batch-owner\",\"password\":\"Test-pass1\"}";
        request("POST","auth/register",login,201);
        long other = request("POST","rooms","{\"name\":\"Other\"}",201).get("id").asLong();
        request("POST","auth/register",login.replace("batch-owner","batch-target"),201);
        long a = request("POST","rooms","{\"name\":\"Kitchen\"}",201).get("id").asLong();
        long b = request("POST","rooms","{\"name\":\"Hall\"}",201).get("id").asLong();
        long x = request("POST","items","{\"name\":\"Tea\",\"roomId\":"+a+"}",201).get("id").asLong();
        long y = request("POST","items","{\"name\":\"Milk\"}",201).get("id").asLong();
        request("POST","rooms/batch-delete","{\"ids\":[]}",400);
        request("POST","items/batch-delete","{\"ids\":[0]}",400);
        request("POST","rooms/batch-delete","{\"ids\":["+a+","+other+"]}",404);
        assertEquals(2,request("GET","rooms","",200).size());
        request("POST","rooms/batch-delete","{\"ids\":["+a+","+b+"]}",204);
        assertEquals(0,request("GET","rooms","",200).size());
        assertTrue(request("GET","items/"+x,"",200).path("roomId").isNull());
        request("POST","items/batch-delete","{\"ids\":["+x+","+y+","+x+"]}",204);
        assertEquals(0,request("GET","items","",200).size());
    }

    @Test void passwordChange() throws Exception {
        String login = "{\"username\":\"password-test\",\"password\":\"Old-pass1\"}";
        String change = "{\"currentPassword\":\"Old-pass1\",\"newPassword\":\"New-pass1\"}";
        String path = "auth/password";
        request("POST","auth/logout","{}",204);
        request("PUT",path,change,401);
        request("POST","auth/register","{\"username\":\"weak-user\",\"password\":\"test-pass\"}",400);
        request("POST","auth/register","{\"username\":\"weak-user\",\"password\":\"Test-pass\"}",400);
        request("POST","auth/register","{\"username\":\"weak-user\",\"password\":\"TEST-PASS1\"}",400);
        request("POST","auth/register","{\"username\":\"weak-user\",\"password\":\"test-pass1\"}",400);
        request("POST","auth/register",login,201);
        assertEquals(true, request("GET","auth/username?username=unused-name","",200).path("available").asBoolean());
        assertEquals(false, request("GET","auth/username?username=password-test","",200).path("available").asBoolean());
        assertEquals(false, request("GET","auth/username?username=Password-Test","",200).path("available").asBoolean());
        assertEquals(false, request("GET","auth/username?username=admin","",200).path("available").asBoolean());
        request("GET","auth/username?username=","",400);
        request("POST","auth/register","{\"username\":\"Password-Test\",\"password\":\"Old-pass1\"}",409);
        request("PUT",path,change.replace("Old-pass1","wrong"),400);
        request("PUT",path,change.replace("New-pass1","Old-pass1"),400);
        request("PUT",path,change.replace("New-pass1","short"),400);
        request("PUT",path,change.replace("New-pass1","new-password"),400);
        request("PUT",path,change,204);
        request("GET","auth/me","",401);
        request("POST","auth/login",login,401);
        var user = request("POST","auth/login",login.replace("Old-pass1","New-pass1"),200);
        assertFalse(user.toString().contains("passwordVersion"));
        String issue = "auth/recovery-code/" + user.get("id").asLong();
        request("POST","auth/recovery-code/1","{}",403);
        String first = request("POST",issue,"{}",200).get("code").asText();
        request("POST","auth/login",admin,200);
        String code = request("POST",issue,"{}",200).get("code").asText();
        request("POST","auth/logout","{}",204);
        String body = """
            {"username":"password-test","code":"%s","newPassword":"Final-pass1"}
            """.formatted(code);
        request("PUT","auth/recover",body.replace(code,first),400);
        request("PUT","auth/recover",body.replace("password-test","admin"),400);
        request("PUT","auth/recover",body.replace("Final-pass1","final-password"),400);
        request("PUT","auth/recover",body,204);
        request("PUT","auth/recover",body,400);
        request("POST","auth/login",login.replace("Old-pass1","New-pass1"),401);
        request("POST","auth/login",login.replace("Old-pass1","Final-pass1"),200);
        request("POST","auth/login",login.replace("password-test","Password-Test").replace("Old-pass1","Final-pass1"),200);
        request("POST","auth/login",admin.replace("\"admin\"","\"Admin\""),200);
    }

    @Test void isolation() throws Exception {
        for (String path : new String[]{"rooms","items","floor-plans","admin/users","admin/performance","profile"})
            request("GET",path,"",401);
        String login = "{\"username\":\"private-user\",\"password\":\"Test-pass1\"}";
        long uid = request("POST","auth/register",login,201).get("id").asLong();
        String rolePath = "admin/users/"+uid+"/role";
        String member = "{\"role\":\"MEMBER\"}";
        request("GET","admin/users","",403);
        request("GET","admin/performance","",403);
        request("PUT",rolePath,member,403);
        String roomBody = "{\"name\":\"private-room\"}";
        long room = request("POST","rooms",roomBody,201).get("id").asLong();
        long item = request("POST","items","{\"name\":\"tea\",\"roomId\":"+room+"}",201).get("id").asLong();
        long plan = request("POST","floor-plans",roomBody,201).get("id").asLong();
        long aid = request("POST","auth/login",admin,200).get("id").asLong();
        var metrics=request("GET","admin/performance","",200);
        assertTrue(metrics.path("heapMax").asLong()>0);
        assertTrue(metrics.path("mysql").path("max").asInt()>0);
        assertFalse(metrics.path("history").isEmpty());
        assertFalse(metrics.toString().contains("private-room"));
        for (var entry : request("GET","admin/users","",200)) {
            assertEquals(java.util.Set.of("id", "username", "status", "role", "createdAt", "updatedAt"),
                    entry.propertyNames());
        }
        request("PUT","admin/users/"+aid+"/role",member,403);
        request("PUT",rolePath,"{\"role\":\"UNKNOWN\"}",400);
        request("PUT",rolePath,member,200);
        request("GET","rooms/"+room,"",404);
        request("DELETE","rooms/"+room,"",404);
        request("GET","items/"+item,"",404);
        request("DELETE","items/"+item+"/room","",404);
        request("GET","floor-plans/"+plan,"",404);
        request("POST","items","{\"name\":\"x\",\"roomId\":"+room+"}",404);
        long own = request("POST","rooms",roomBody,201).get("id").asLong();
        request("DELETE","rooms/"+own,"",204);
        assertEquals("MEMBER",request("POST","auth/login",login,200).get("role").asString());
        request("GET","admin/users","",403);
        request("GET","admin/performance","",403);
        assertEquals(room,request("GET","items/"+item,"",200).get("roomId").asLong());
        assertEquals(plan,request("GET","floor-plans/default","",200).get("id").asLong());
    }

    private java.util.concurrent.CompletableFuture<Integer> sendStock(String path,String method,String body,String key) {
        var builder=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/"+path))
                .header("Content-Type","application/json");
        if (key!=null) builder.header("Idempotency-Key",key);
        return client.sendAsync(builder.method(method,HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString()).thenApply(HttpResponse::statusCode);
    }

    @Test void sharedStockStream() throws Exception {
        String guest="{\"username\":\"stream-guest\",\"password\":\"Test-pass1\"}";
        long member=request("POST","auth/register",guest,201).path("id").asLong();
        request("POST","auth/register","{\"username\":\"stream-owner\",\"password\":\"Test-pass1\"}",201);
        request("POST","family/invitations","{\"username\":\"stream-guest\",\"role\":\"GUEST\"}",204);
        String invite=request("GET","family","",200).path("sent").get(0).path("id").asString();
        String base="http://localhost:"+port+"/api/";
        var reader=HttpClient.newBuilder().cookieHandler(new java.net.CookieManager(null,java.net.CookiePolicy.ACCEPT_ALL)).build();
        var stream=HttpRequest.newBuilder(URI.create(base+"items/events")).header("Accept","text/event-stream").build();
        assertEquals(401,reader.send(stream,HttpResponse.BodyHandlers.discarding()).statusCode());
        var login=HttpRequest.newBuilder(URI.create(base+"auth/login")).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(guest)).build();
        assertEquals(200,reader.send(login,HttpResponse.BodyHandlers.discarding()).statusCode());
        var accept=HttpRequest.newBuilder(URI.create(base+"family/invitations/"+invite+"/accept"))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        assertEquals(204,reader.send(accept,HttpResponse.BodyHandlers.discarding()).statusCode());
        var response=reader.sendAsync(stream,HttpResponse.BodyHandlers.ofLines()).get(10,java.util.concurrent.TimeUnit.SECONDS);
        assertEquals(200,response.statusCode());
        try(var lines=response.body()) {
            var events=lines.filter(l->l.startsWith("event:")).iterator();
            java.util.function.Supplier<String> next=()->java.util.concurrent.CompletableFuture.supplyAsync(events::next)
                    .orTimeout(8,java.util.concurrent.TimeUnit.SECONDS).join();
            assertEquals("event:locations",next.get());
            request("POST","items","{\"name\":\"Milk\"}",201);
            assertEquals("event:stock",next.get());
            request("POST","rooms","{\"name\":\"Hall\"}",201);
            assertEquals("event:locations",next.get());
            request("DELETE","family/members/"+member,"",204);
            request("POST","items","{\"name\":\"Tea\"}",201);
            assertEquals("event:reset",next.get());
        }
    }

    @Test void concurrentInventory() throws Exception {
        request("POST","auth/register","{\"username\":\"concurrent-stock\",\"password\":\"Test-pass1\"}",201);
        String key=java.util.UUID.randomUUID().toString();
        String body="{\"name\":\"Milk\",\"quantity\":10}";
        var first=sendStock("items","POST",body,key);
        var retry=sendStock("items","POST",body,key);
        assertEquals(201,first.join());
        assertEquals(201,retry.join());
        assertEquals(409,sendStock("items","POST",body.replace("10","11"),key).join());
        var items=request("GET","items","",200);
        assertEquals(1,items.size());
        String path="items/"+items.get(0).path("id").asLong();
        String edit="{\"version\":1,\"name\":\"Milk\",\"quantity\":10}";
        var a=sendStock(path,"PUT",edit,null);
        var b=sendStock(path,"PUT",edit.replace("Milk","Tea"),null);
        assertEquals(java.util.List.of(200,409),java.util.stream.Stream.of(a.join(),b.join()).sorted().toList());
        request("PUT",path,body,409);
        String delta=path+"/delta";
        String k=java.util.UUID.randomUUID().toString();
        var x=sendStock(delta,"POST","{\"delta\":-3}",k);
        var y=sendStock(delta,"POST","{\"delta\":-2}",java.util.UUID.randomUUID().toString());
        assertEquals(204,x.join());
        assertEquals(204,y.join());
        assertEquals(204,sendStock(delta,"POST","{\"delta\":-3}",k).join());
        assertEquals(409,sendStock(delta,"POST","{\"delta\":-6}",java.util.UUID.randomUUID().toString()).join());
        var current=request("GET",path,"",200);
        assertEquals(5,current.path("quantity").asInt());
        assertEquals(4,current.path("version").asInt());
        request("DELETE",path+"?version=1","",409);
        request("DELETE",path+"?version=4","",204);
    }

    @Test void assignments() throws Exception {
        long room = request("POST", "rooms", "{\"name\":\"厨房\"}", 201).get("id").asLong();
        String roomPath = "rooms/" + room;
        request("POST", "rooms", "{\"name\":\"厨房\"}", 409);
        request("PUT", roomPath, "{\"name\":\"餐厅\"}", 200);
        assertEquals("餐厅", request("GET", roomPath, "", 200).get("name").asString());
        long other = request("POST", "rooms", "{\"name\":\"客厅\"}", 201).get("id").asLong();
        assertEquals(2, request("GET", "rooms", "", 200).size());
        var item = request("POST", "items", "{\"name\":\"牛奶\"}", 201);
        assertTrue(item.get("roomId").isNull());
        assertTrue(item.get("remainingDays").isNull());
        String path = "items/" + item.get("id").asLong();
        request("PUT", path + "/room/" + room, "", 200);
        request("PUT", path + "/room/" + other, "", 200);
        assertEquals(other, request("GET", path + "/room", "", 200).get("roomId").asLong());
        request("DELETE", path + "/room", "", 204);
        request("GET", path + "/room", "", 404);
        request("PUT", path, "{\"version\":4,\"name\":\"牛奶\",\"roomId\":" + room + "}", 200);
        assertEquals(1, request("GET", "items?roomId=" + room, "", 200).size());
        request("DELETE", roomPath, "", 204);
        assertTrue(request("GET", path, "", 200).get("roomId").isNull());
        request("DELETE", path, "", 204);
        request("GET", path, "", 404);
        request("DELETE", "rooms/" + other, "", 204);
    }

    @Test void expiryAndRollback() throws Exception {
        request("POST", "items", "{\"name\":\" \"}", 400);
        request("POST", "items", "{\"name\":\"x\",\"quantity\":0}", 400);
        request("POST", "items", "{\"name\":\"x\",\"roomId\":9999}", 404);
        assertTrue(request("GET", "items", "", 200).isEmpty());
        long room = request("POST", "rooms", "{\"name\":\"储藏室\"}", 201).get("id").asLong();
        for (int n : new int[]{-1, 0, 7}) {
            var end = LocalDate.now(ZoneId.of("Asia/Shanghai")).plusDays(n);
            var item = request("POST", "items",
                "{\"name\":\"苹果\",\"roomId\":" + room + ",\"expiresOn\":\"" + end + "\"}", 201);
            String path = "items/" + item.get("id").asLong();
            assertEquals(n, request("GET", "items", "", 200).get(0).get("remainingDays").asInt());
            request("PUT", path, "{\"version\":1,\"name\":\"错误\",\"roomId\":9999}", 404);
            assertEquals("苹果", request("GET", path, "", 200).get("name").asString());
            request("DELETE", path, "", 204);
            request("GET", path + "/room", "", 404);
        }
        request("DELETE", "rooms/" + room, "", 204);
    }

    @Test void inventoryTransfer() throws Exception {
        String from="{\"username\":\"transfer-source\",\"password\":\"Transfer-pass1\"}";
        String to=from.replace("source","target");
        request("POST","auth/register",from,201);
        long kitchen=request("POST","rooms","""
                {"name":"厨房","description":"food","imageUrl":"https://example.org/k.png"}
                """,201).path("id").asLong();
        request("POST","rooms","{\"name\":\"Empty\"}",201);
        String tea="""
                {"name":"茶 🍵","description":"绿茶","roomId":%d,"quantity":3,"expiresOn":"2030-08-15","imageUrl":"https://example.org/t.png"}
                """.formatted(kitchen);
        request("POST","items",tea,201);
        request("POST","items",tea,201);
        request("POST","items","{\"name\":\"笔\"}",201);
        String export="inventory/export",restore="inventory/import";
        var all=request("GET",export,"",200);
        assertEquals(2,all.path("rooms").size());
        assertEquals(3,all.path("items").size());
        assertFalse(all.toString().contains("roomId"));
        assertEquals(1,request("GET",export+"?scope=items","",200).path("rooms").size());
        var onlyRooms=request("GET",export+"?scope=rooms","",200);
        assertTrue(onlyRooms.path("items").isEmpty());
        request("POST","auth/register",to,201);
        String snapshot=all.toString();
        request("POST",restore,snapshot.replace("2030-08-15","2030-02-31"),400);
        request("POST",restore,snapshot.replace("\"quantity\":1","\"quantity\":1.2"),400);
        request("POST",restore,snapshot.replace("\"room\":\"厨房\"","\"room\":\"no\""),400);
        request("POST",restore,snapshot.replace("housekeeper.inventory","housekeeper.prompts"),400);
        assertTrue(request("GET","rooms","",200).isEmpty());
        var result=request("POST",restore,snapshot,200);
        assertEquals(2,result.path("addedRooms").asInt());
        assertEquals(3,result.path("addedItems").asInt());
        assertEquals(all,request("GET",export,"",200));
        var again=request("POST",restore,snapshot,200);
        assertEquals(3,again.path("skippedItems").asInt());
        assertEquals(0,again.path("addedRooms").asInt());
        assertEquals(3,request("GET","items","",200).size());
        assertEquals(2,request("POST",restore,onlyRooms.toString(),200).path("reusedRooms").asInt());
        request("POST","auth/login",from,200);
        assertEquals(all,request("GET",export,"",200));
    }

    @Test void planCacheReads() throws Exception {
        request("POST","auth/register","{\"username\":\"plan-cache\",\"password\":\"Test-pass1\"}",201);
        long id=request("POST","rooms","{\"name\":\"Hall\"}",201).get("id").asLong();
        String path="floor-plans/"+request("POST","floor-plans","{\"name\":\"Home\"}",201).get("id").asLong();
        request("GET",path,"",200);
        String layout="""
            {"version":1,"canvasWidth":800,"canvasHeight":600,"backgroundColor":"#abcdef","elements":[
            {"elementType":"ROOM","floorMaterial":"OAK","roomId":%d,"x":0,"y":0,"width":300,"height":250,"fillColor":"#abcdef","borderColor":"#345678"}]}
            """.formatted(id);
        var saved=request("PUT",path+"/layout",layout,200);
        assertEquals(saved,request("GET","floor-plans/default","",200));
        assertEquals(saved,request("GET",path,"",200));
        request("POST","rooms/batch-delete","{\"ids\":["+id+"]}",204);
        var unbound=request("GET",path,"",200);
        assertTrue(unbound.at("/elements/0/roomId").isNull());
        assertEquals(3,unbound.path("version").asInt());
        request("DELETE",path+"?version=3","",204);
        request("GET",path,"",404);
        request("GET","floor-plans/default","",204);
    }

    @Test void furnitureInventory() throws Exception {
        String login = "{\"username\":\"furniture-test\",\"password\":\"Test-pass1\"}";
        request("POST","auth/register",login,201);
        long kitchen = request("POST","rooms","{\"name\":\"Kitchen\"}",201).get("id").asLong();
        long pantry = request("POST","rooms","{\"name\":\"Pantry\"}",201).get("id").asLong();
        String path = "floor-plans/" + request("POST","floor-plans","{\"name\":\"Flat\"}",201).get("id").asLong();
        String layout = """
            {"version":1,"canvasWidth":800,"canvasHeight":600,"backgroundColor":"#abcdef","elements":[
            {"elementType":"ROOM","floorMaterial":"OAK","roomId":%d,"x":0,"y":0,"width":300,"height":250,"fillColor":"#abcdef","borderColor":"#345678"},
            {"elementType":"ROOM","roomId":%d,"x":300,"y":0,"width":300,"height":250,"fillColor":"#abcdef","borderColor":"#345678"},
            {"elementType":"FURNITURE","furnitureStyle":"CABINET","quarterTurns":0,"label":"Cabinet","x":50,"y":30,"width":100,"height":100,"fillColor":"#abcdef","borderColor":"#345678"}]}
            """.formatted(kitchen,pantry);
        var plan = request("PUT",path+"/layout",layout,200);
        assertEquals("OAK",plan.at("/elements/0/floorMaterial").asString());
        assertEquals("CABINET",plan.get("elements").get(2).get("furnitureStyle").asString());
        long key = plan.get("elements").get(2).get("furnitureId").asLong();
        assertEquals(kitchen,request("GET","floor-plans/furniture","",200).get(0).get("roomId").asLong());
        String batch="""
            {"items":[{"name":"A","roomId":%d,"quantity":2,"furnitureId":%d},
                      {"name":"B","roomId":%d,"quantity":3,"furnitureId":%d}]}
            """;
        request("POST","items/batch",batch.formatted(kitchen,key,pantry,key),409);
        assertTrue(request("GET","items","",200).isEmpty());
        var saved=request("POST","items/batch",batch.formatted(kitchen,key,kitchen,key),201);
        assertEquals("A",saved.at("/0/name").asString());
        assertEquals(key,saved.at("/1/furnitureId").asLong());
        request("POST","items/batch-delete","{\"ids\":["+saved.at("/0/id")+","+saved.at("/1/id")+"]}",204);
        String body = "{\"name\":\"Tea\",\"furnitureId\":"+key+"}";
        var tea = request("POST","items",body,201);
        String item = "items/"+tea.get("id").asLong();
        assertEquals(kitchen,tea.get("roomId").asLong());
        assertEquals(1,request("GET","items?furnitureId="+key,"",200).size());
        var backup=request("GET","inventory/export","",200);
        assertEquals("Cabinet",backup.at("/items/0/furniture/name").asString());
        assertEquals(1,request("POST","inventory/import",backup.toString(),200).path("skippedItems").asInt());
        var drawing=request("GET","floor-plans/export","",200);
        assertEquals("OAK",drawing.at("/plans/0/elements/0/floorMaterial").asString());
        assertEquals(drawing,request("GET","floor-plans/export?id="+plan.path("id").asLong(),"",200));
        request("POST","auth/register",login.replace("furniture-test","no-furniture"),201);
        var imported=request("POST","inventory/import",backup.toString(),200);
        assertEquals(1,imported.path("unmatchedFurniture").asInt());
        assertEquals("Kitchen",request("GET","inventory/export","",200).at("/items/0/room").asString());
        request("POST","auth/register",login.replace("furniture-test","with-plan"),201);
        request("GET","floor-plans/export?id="+plan.path("id").asLong(),"",404);
        request("POST","floor-plans/import",drawing.toString().replace("CABINET","INVALID"),400);
        request("POST","floor-plans/import",drawing.toString().replace("OAK","INVALID"),400);
        assertEquals(0,request("GET","floor-plans","",200).size());
        assertEquals(0,request("GET","rooms","",200).size());
        assertEquals(1,request("POST","floor-plans/import",drawing.toString(),200).path("addedPlans").asInt());
        assertEquals(1,request("POST","floor-plans/import",drawing.toString(),200).path("skippedPlans").asInt());
        assertEquals(0,request("POST","inventory/import",backup.toString(),200).path("unmatchedFurniture").asInt());
        assertEquals("Cabinet",request("GET","inventory/export","",200).at("/items/0/furniture/name").asString());

        assertEquals(1,request("POST","inventory/import",backup.toString(),200).path("skippedItems").asInt());
        var original=request("GET","floor-plans/furniture","",200).get(0);
        request("DELETE","rooms/"+original.path("roomId").asLong(),"",204);
        String standalone="{\"items\":[{\"name\":\"Pen\",\"quantity\":1,\"furnitureId\":"+original.path("id").asLong()+"}]}";
        var pen=request("POST","items/batch",standalone,201).get(0);
        assertEquals(original.path("id"),pen.path("furnitureId"));
        assertTrue(pen.path("roomId").isNull());
        request("DELETE","items/"+pen.path("id").asLong(),"",204);
        var repaired=request("POST","floor-plans/import",drawing.toString(),200);
        assertEquals(1,repaired.path("repairedPlans").asInt());
        assertEquals(1,request("GET","floor-plans","",200).size());
        assertEquals(original.path("id"),request("GET","floor-plans/furniture","",200).get(0).path("id"));
        assertEquals(drawing.at("/plans"),request("GET","floor-plans/export","",200).at("/plans"));
        assertEquals("Kitchen",request("GET","inventory/export","",200).at("/items/0/room").asString());
        request("POST","auth/login",admin,200);
        request("POST","items",body,404);
        assertTrue(request("GET","items?furnitureId="+key,"",200).isEmpty());
        request("POST","auth/login",login,200);
        String moved = layout.replace("\"version\":1","\"version\":2").replace("\"x\":50","\"furnitureId\":"+key+",\"x\":350")
                .replace("Cabinet","Shelf").replace("CABINET","DESK").replace("\"quarterTurns\":0","\"quarterTurns\":1");
        request("PUT",path+"/layout",moved.replace("DESK","UNKNOWN"),400);
        request("PUT",path+"/layout",moved.replace("\"furnitureId\":"+key+",", "\"furnitureId\":999999,"),400);
        request("PUT",path+"/layout",moved,200);
        var desk = request("GET",path,"",200).get("elements").get(2);
        assertEquals("DESK",desk.get("furnitureStyle").asString());
        assertEquals(1,desk.get("quarterTurns").asInt());
        assertEquals(key,desk.get("furnitureId").asLong());
        var stored = request("GET",item,"",200);
        assertEquals("Shelf",stored.get("furnitureName").asString());
        assertEquals(pantry,stored.get("roomId").asLong());
        request("PUT",item,body.replace("Tea","Coffee").replace("{","{\"version\":"+request("GET",item,"",200).path("version").asLong()+",").strip(),200);
        request("DELETE",path+"?version=3","",204);
        var kept = request("GET",item,"",200);
        assertTrue(kept.get("furnitureId").isNull());
        assertEquals("Coffee",kept.get("name").asString());
        assertEquals(pantry,kept.get("roomId").asLong());
    }

    @Test void planLifecycle() throws Exception {
        String api = "floor-plans";
        request("GET", api+"/default", "", 204);
        long room = request("POST", "rooms", "{\"name\":\"Studio\"}", 201).get("id").asLong();
        var plan = request("POST", api, "{\"name\":\"Home\"}", 201);
        assertTrue(plan.get("isDefault").asBoolean());
        String path = api+"/"+plan.get("id").asLong();
        String layout = """
            {"version":1,"canvasWidth":1200,"canvasHeight":800,"backgroundColor":"#abcdef",
             "elements":[{"elementType":"ROOM","floorMaterial":"OAK","roomId":%d,"x":0,"y":0,"width":160,"height":140,
             "fillColor":"#abcdef","borderColor":"#345678","points":"0,0 1000,0 0,1000"}]}
            """.formatted(room);
        String outline = "0,0 1000,0 1000,500 600,500 600,1000 0,1000";
        layout = layout.replace("]}", """
            ,{"elementType":"WALL","x":0,"y":0,"width":600,"height":400,
             "fillColor":"#37485e","borderColor":"#1f3042","points":"%s"}]}
            """.formatted(outline));
        request("PUT", path+"/layout", layout.replace(outline,"0,0 500,0 1000,0"), 400);
        request("PUT", path+"/layout", layout.replace(outline,"0,0 1001,0 0,600"), 400);
        request("PUT", path+"/layout", layout.replace("160","1400"), 400);
        request("PUT", path+"/layout", layout, 200);
        request("PUT", path+"/layout", layout, 409);
        assertEquals(outline, request("GET",path,"",200).get("elements").get(1).get("points").asString());
        assertEquals(room, request("GET", api+"/default","",200).get("elements").get(0).get("roomId").asLong());
        request("DELETE","rooms/"+room,"",204);
        assertTrue(request("GET",path,"",200).get("elements").get(0).get("roomId").isNull());
        var second = request("POST", api, "{\"name\":\"Flat\",\"isDefault\":true}", 201);
        assertTrue(second.get("isDefault").asBoolean());
        request("DELETE",api+"/"+second.get("id").asLong()+"?version=1","",204);
        var current = request("GET",api+"/default","",200);
        assertEquals("Home",current.get("name").asString());
        request("DELETE",path+"?version="+current.get("version").asInt(),"",204);
    }

    @org.springframework.beans.factory.annotation.Autowired
    org.springframework.jdbc.core.JdbcTemplate db;

    @Test void users() throws Exception {
        var anonymous = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/users")).build();
        assertEquals(403, client.send(anonymous, HttpResponse.BodyHandlers.discarding()).statusCode());
        request("POST", "users", "{\"username\":\"amy\"}", 400);
        String body = "{\"username\":\"amy\",\"password\":\"Test-pass1\"}";
        var user = request("POST", "users", body, 201);
        long id = user.get("id").asLong();
        String path = "users/" + id;
        assertEquals("USER", user.get("role").asString());
        assertFalse(user.toString().contains("password"));
        String query = "SELECT password_hash FROM users WHERE id=?";
        String hash = db.queryForObject(query, String.class, id);
        assertNotEquals("Test-pass1", hash);
        assertEquals(8192, db.queryForObject("SELECT max_context FROM user_configs WHERE user_id=?", Integer.class, id));
        request("POST", "users", body, 409);
        assertTrue(request("GET", "users", "", 200).size() >= 2);
        request("PUT", path, "{\"username\":\"ann\",\"status\":\"DISABLED\",\"role\":\"ADMIN\"}", 200);
        assertEquals("DISABLED", request("GET", path, "", 200).get("status").asString());
        assertEquals(hash, db.queryForObject(query, String.class, id));
        request("DELETE", path, "", 204);
        request("GET", path, "", 404);
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM user_configs WHERE user_id=?", Integer.class, id));
    }
    @Test void auditFollowsHouseholdAndCommitsWithStock() throws Exception {
        String host="{\"username\":\"audit-host\",\"password\":\"Test-pass1\"}";
        String member=host.replace("audit-host","audit-member");
        long person=request("POST","auth/register",member,201).path("id").asLong();
        request("POST","auth/register",host,201);
        String audit="family/audit", on="{\"enabled\":true}";
        assertFalse(request("GET",audit,"",200).path("enabled").asBoolean());
        request("PUT",audit,on,204);
        long room=request("POST","rooms","{\"name\":\"Pantry\"}",201).path("id").asLong();
        request("PUT","rooms/"+room,"{\"name\":\"Kitchen\"}",200);
        request("POST","family/invitations","{\"username\":\"audit-member\",\"role\":\"MEMBER\"}",204);
        String invite=request("GET","family","",200).path("sent").get(0).path("id").asString();
        request("POST","auth/login",member,200);
        request("POST","family/invitations/"+invite+"/accept","",204);
        request("GET",audit,"",403);
        request("PUT",audit,on,403);
        String item="{\"name\":\"Milk\",\"quantity\":2,\"roomId\":"+room+"}";
        long id=request("POST","items",item,201).path("id").asLong();
        request("PUT","items/"+id,item.replace(":2,",":5,\"version\":1,"),200);
        request("POST","items/batch-delete","{\"ids\":["+id+",9999999]}",404);
        request("POST","items/batch-delete","{\"ids\":["+id+"]}",204);
        request("POST","auth/login",host,200);
        request("PUT","family/members/"+person,"{\"role\":\"MANAGER\"}",204);
        request("POST","auth/login",member,200);
        request("PUT",audit,on,403);
        var rows=request("GET",audit+"?topic=STOCK&actor=audit-member","",200).path("entries");
        assertEquals(3,rows.size());
        assertEquals("ITEM_REMOVED",rows.get(0).path("kind").asString());
        assertEquals(2,rows.get(1).path("previous").path("quantity").asInt());
        assertEquals(5,rows.get(1).path("current").path("quantity").asInt());
        assertEquals("Kitchen",rows.get(2).path("current").path("room").asString());
        request("POST","auth/login",host,200);
        request("DELETE","family/members/"+person,"",204);
        request("POST","items",item,201);
        request("DELETE","rooms/"+room,"",204);
        request("PUT",audit,"{\"enabled\":false}",204);
        request("POST","rooms","{\"name\":\"Silent\"}",201);
        var history=request("GET",audit,"",200).path("entries");
        assertEquals(8,history.size());
        assertEquals("ITEM_MOVED",history.get(1).path("kind").asString());
        assertEquals("Pantry",request("GET",audit+"?topic=ROOMS","",200).path("entries").get(1)
            .path("previous").path("name").asString());
        request("POST","auth/login",member,200);
        assertEquals(0,request("GET",audit,"",200).path("entries").size());
    }

    @Test void singleFamilyPermissions() throws Exception {
        String host="{\"username\":\"family-host\",\"password\":\"Test-pass1\"}";
        String guest=host.replace("family-host","family-guest");
        long person=request("POST","auth/register",guest,201).path("id").asLong();
        long personal=request("POST","rooms","{\"name\":\"Private\"}",201).path("id").asLong();
        request("POST","auth/register",host,201);
        request("PUT","family","{\"name\":\"Shared\"}",204);
        request("POST","rooms","{\"name\":\"Kitchen\"}",201);
        long flat=request("POST","floor-plans","{\"name\":\"Flat\"}",201).path("id").asLong();
        String path="family/invitations";
        String body="{\"username\":\"family-guest\",\"role\":\"GUEST\"}";
        request("GET","family/search?username=family-g","",404);
        assertEquals(person,request("GET","family/search?username=family-guest","",200).path("id").asLong());
        assertEquals(person,request("GET","family/search?username=Family-Guest","",200).path("id").asLong());
        request("POST",path,body.replace("family-guest","family-host"),409);
        request("POST",path,body,204);
        request("POST",path,body,409);
        String invite=path+"/"+request("GET","family","",200).path("sent").get(0).path("id").asString();
        request("POST",invite+"/accept","",404);
        request("POST","auth/login",guest,200);
        assertEquals("Shared",request("GET","family","",200).path("received").get(0).path("family").asString());
        request("POST",invite+"/accept","",204);
        assertEquals(2,request("GET","family","",200).path("members").size());
        request("GET","rooms/"+personal,"",404);
        request("GET","floor-plans/"+flat,"",200);
        request("GET","floor-plans/export","",403);
        request("GET","inventory/export","",403);
        String stock="{\"name\":\"Milk\",\"quantity\":2}";
        request("POST","items",stock,403);
        request("POST","items/batch-delete","{\"ids\":[1]}",403);
        request("PUT","family/members/"+person,"{\"role\":\"MANAGER\"}",403);
        request("POST","auth/login",host,200);
        request("PUT","family/members/"+person,"{\"role\":\"MEMBER\"}",204);
        request("POST","auth/login",guest,200);
        request("POST","rooms","{\"name\":\"Study\"}",403);
        long milk=request("POST","items",stock,201).path("id").asLong();
        request("POST","auth/login",host,200);
        request("GET","items/"+milk,"",200);
        request("DELETE","family/members/"+person,"",204);
        request("POST","auth/login",guest,200);
        request("GET","items/"+milk,"",404);
        request("GET","rooms/"+personal,"",200);
    }
    @Test void pagedFamilyStock() throws Exception {
        request("POST","auth/register","{\"username\":\"pages-demo\",\"password\":\"Test-pass1\"}",201);
        var today=LocalDate.now(ZoneId.of("Asia/Shanghai"));
        long room=request("POST","rooms","{\"name\":\"Kitchen\"}",201).path("id").asLong();
        request("POST","items","""
            {"name":"A%%_","quantity":2,"roomId":%d,"expiresOn":"%s"}
            """.formatted(room,today.minusDays(1)),201);
        request("POST","items","""
            {"name":"Tea","quantity":3,"expiresOn":"%s"}
            """.formatted(today.plusDays(7)),201);
        request("POST","items","{\"name\":\"Bag\"}",201);
        var summary=request("GET","items/overview","",200);
        assertEquals(3,summary.path("records").asInt());
        assertEquals(6,summary.path("quantity").asInt());
        assertEquals(3,summary.path("soon").asInt());
        assertEquals(2,summary.path("late").asInt());
        assertEquals(2,summary.at("/rooms/"+room).asInt());
        assertEquals("A%_",summary.at("/due/0/name").asString());
        assertEquals("Bag",summary.at("/recent/0/name").asString());
        assertEquals("Tea",request("GET","items/page?size=1&page=2","",200).at("/rows/0/name").asString());
        assertEquals(2,request("GET","items/page?unassigned=true","",200).path("records").asInt());
        assertEquals(1,request("GET","items/page?q=a%25_&roomId="+room,"",200).path("records").asInt());
        assertEquals(1,request("GET","items/page?status=late","",200).path("records").asInt());
        assertEquals(1,request("GET","items/page?status=soon","",200).path("records").asInt());
        var last=request("GET","items/page?status=due&expiry=true&size=1&page=7","",200);
        assertEquals(2,last.path("page").asInt());
        assertEquals("Tea",last.at("/rows/0/name").asString());
        request("GET","items/page?size=101","",400);
        request("GET","items/page?page=0","",400);
    }

    @org.springframework.beans.factory.annotation.Autowired com.housekeeper.services.InvitationExpiry expiry;
    @Test void expiredInvitationsAreRemovedEvenWithoutRedis() throws Exception {
        request("POST","auth/register","{\"username\":\"expire-a\",\"password\":\"Test-pass1\"}",201);
        request("POST","auth/register","{\"username\":\"expire-b\",\"password\":\"Test-pass1\"}",201);
        String body="{\"username\":\"expire-a\",\"role\":\"GUEST\"}";
        request("POST","family/invitations",body,204);
        String previous=request("GET","family","",200).at("/sent/0/id").asString();
        db.update("UPDATE family_invitations SET expires_at=0 WHERE id=?",previous);
        assertEquals(0,request("GET","family","",200).path("sent").size());
        expiry.reconcile();
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM family_invitations WHERE id=?",Integer.class,previous));
        request("POST","family/invitations",body,204);
        expiry.reconcile();
        assertEquals(1,request("GET","family","",200).path("sent").size());
    }
}
