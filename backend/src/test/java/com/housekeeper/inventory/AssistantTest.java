package com.housekeeper.inventory;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.housekeeper.services.ModelCatalog;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:assistant;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.sql.init.mode=always",
    "HK_CONFIG_KEY=1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef"
})
class AssistantTest {
    private static final ObjectMapper json = new ObjectMapper();
    private static final AtomicReference<String> summaryInstruction=new AtomicReference<>();
    private static final AtomicReference<JsonNode> sent = new AtomicReference<>();
    private static HttpServer provider;
    private static final java.util.concurrent.CountDownLatch firstToken = new java.util.concurrent.CountDownLatch(1);
    @Autowired JdbcTemplate db;
    @MockitoSpyBean ModelCatalog catalog;
    @Value("${local.server.port}") int port;
    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();

    @DynamicPropertySource
    static void setup(DynamicPropertyRegistry properties) throws Exception {
        properties.add("HK_EMBED_MODELS", () -> "test-embed");
        properties.add("HK_VECTOR_URL", () -> System.getenv().getOrDefault("HK_TEST_VECTOR_URL",""));
        properties.add("HK_VECTOR_PASSWORD", () -> System.getenv().getOrDefault("HK_TEST_VECTOR_PASSWORD",""));
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/chat", exchange -> {
            try (exchange) {
                sent.set(json.readTree(exchange.getRequestBody()));
                String path = exchange.getRequestURI().getPath();
                String expected = path.equals("/chat") ? "test-secret" : path.substring(6) + "-key";
                boolean valid = ("Bearer " + expected).equals(exchange.getRequestHeaders().getFirst("Authorization"));
                byte[] response = """
                    {"choices":[{"message":{"content":"厨房"}}],"usage":{"prompt_tokens":120,"completion_tokens":20,"total_tokens":140}}
                    """.getBytes(StandardCharsets.UTF_8);
                var messages = sent.get().path("messages");
                if (messages.at("/1/content").asString("").equals("偏好测试茶")) {
                    assertFalse(sent.get().has("tools"));
                    String content=json.writeValueAsString(java.util.Map.of("subject","茶","category","preference","quote","偏好测试茶"));
                    response=json.writeValueAsBytes(java.util.Map.of("choices",java.util.List.of(
                            java.util.Map.of("message",java.util.Map.of("content",content)))));
                }
                if (messages.get(0).path("content").asString().startsWith("Summarize earlier chat")) {
                    assertFalse(sent.get().has("tools"));
                    summaryInstruction.set(messages.get(0).path("content").asString());
                    assertFalse(sent.get().has("stream"));
                    if (messages.toString().contains("fail-summary")) {
                        exchange.sendResponseHeaders(502,-1);
                        return;
                    }
                    assertTrue(messages.toString().contains("old answer"));
                }
                if (sent.get().path("stream").asBoolean(false)) {
                    exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
                    exchange.sendResponseHeaders(200, 0);
                    var out = exchange.getResponseBody();
                    out.write("""
                        data: {"choices":[{"delta":{"content":"厨"}}]}

                        """.getBytes(StandardCharsets.UTF_8));
                    out.flush();
                    try {
                        if (!firstToken.await(5, java.util.concurrent.TimeUnit.SECONDS)) return;
                    } catch (InterruptedException e) { throw new java.io.IOException(e); }
                    if (messages.get(1).path("content").asString().equals("disconnect")) return;
                    out.write("""
                        data: {"choices":[{"delta":{"content":"房"}}]}

                        data: {"choices":[],"usage":{"total_tokens":42}}

                        data: [DONE]

                        """.getBytes(StandardCharsets.UTF_8));
                    return;
                }
                if (sent.get().has("tools") && messages.size()==4 && (path.equals("/chat") || path.equals("/chat/deepseek"))) {
                    assertFalse(messages.toString().contains("milk"));
                    response = json.writeValueAsBytes(java.util.Map.of("usage",java.util.Map.of("prompt_tokens",50,"completion_tokens",8),"choices",java.util.List.of(java.util.Map.of(
                        "message",java.util.Map.of("role","assistant","tool_calls",java.util.List.of(java.util.Map.of(
                            "id","a","type","function","function",java.util.Map.of("name",messages.get(3).path("content").asString().equals("locate")?"space":"inventory","arguments",
                            messages.get(3).path("content").asString().equals("locate") ? "{\"query\":\"locate\",\"keyword\":\"milk\"}" :
                            messages.get(3).path("content").asString().startsWith("stock") ? "{\"query\":\"rooms\",\"keyword\":\"厨房\"}" :
                            "{\"query\":\"search\",\"keyword\":\"milk\"}"))))))));
                }
                if (messages.size()==6 && java.util.Set.of("stock","stockBatch","update").contains(messages.get(3).path("content").asString())) {
                    long id = json.readTree(messages.get(5).get("content").asString()).get("results").get(0).get("id").asLong();
                    response = json.writeValueAsBytes(java.util.Map.of("choices",java.util.List.of(java.util.Map.of(
                        "message",java.util.Map.of("tool_calls",java.util.List.of(java.util.Map.of(
                            "function",java.util.Map.of("name","propose","arguments",
                            json.writeValueAsString(messages.get(3).path("content").asString().equals("stockBatch") ?
                                java.util.Map.of("action","add","items",java.util.List.of(
                                    java.util.Map.of("roomId",id,"name","鸡蛋","quantity",6),
                                    java.util.Map.of("roomId",id,"name","面包","quantity",1))) :
                                messages.get(3).path("content").asString().equals("stock") ?
                                java.util.Map.of("action","add","roomId",id,"name","鸡蛋","quantity",6) :
                                java.util.Map.of("action","update","id",id,"quantity",3))))))))));
                }
                if(messages.at("/1/content/1/type").asString("").equals("image_url")) {
                    String content=json.writeValueAsString(java.util.Map.of("items",java.util.List.of(
                        java.util.Map.of("name","Milk","quantity",2,"roomId",123,"expiresOn","2030-02-30"),
                        java.util.Map.of("name","Apple","quantity",1,"expiresOn","2030-01-15"))));
                    response=json.writeValueAsBytes(java.util.Map.of("choices",java.util.List.of(
                        java.util.Map.of("message",java.util.Map.of("content",content)))));
                }
                exchange.sendResponseHeaders(valid ? 200 : 401, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        provider.createContext("/embed", exchange -> {
            try (exchange) {
                var texts = json.readTree(exchange.getRequestBody()).path("input");
                if (Boolean.getBoolean("test.localOllama") && texts.get(0).asString().equals("帮我买牛奶，应该选什么规格？")) {
                    var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:11434/api/embed"))
                            .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(
                                    java.util.Map.of("model","qwen3-embedding:0.6b","input",texts)))).build();
                    try {
                        var actual = HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofByteArray());
                        exchange.sendResponseHeaders(actual.statusCode(),actual.body().length);
                        exchange.getResponseBody().write(actual.body());
                    } catch (InterruptedException e) { throw new java.io.IOException(e); }
                    return;
                }
                var vectors = new java.util.ArrayList<int[]>();
                for (var text : texts) {
                    if (text.asString().contains("offline")) { exchange.sendResponseHeaders(503,-1); return; }
                    vectors.add(text.asString().contains("牛奶") ? new int[]{3,0} : new int[]{0,2});
                }
                byte[] body = json.writeValueAsBytes(java.util.Map.of("embeddings",vectors));
                exchange.sendResponseHeaders(200,body.length);
                exchange.getResponseBody().write(body);
            }
        });
        properties.add("HK_EMBED_URL", () -> "http://127.0.0.1:" + provider.getAddress().getPort() + "/embed");
        provider.createContext("/facts", exchange -> {
            try(exchange) {
                var input=json.readTree(exchange.getRequestBody());
                var raw=input.at("/messages/1/content").asString();
                String subject=raw.contains("电池")?"电池":"牛奶";
                String category=raw.contains("临时")?"skip":subject.equals("电池")?"storage":"preference";
                String content=json.writeValueAsString(java.util.Map.of("subject",subject,"category",category,"quote",raw));
                byte[] body=json.writeValueAsBytes(java.util.Map.of("message",java.util.Map.of("content",content)));
                exchange.sendResponseHeaders(200,body.length);
                exchange.getResponseBody().write(body);
            }
        });
        properties.add("HK_FACT_URL", () -> Boolean.getBoolean("test.localFacts")
                ? "http://127.0.0.1:11434/api/chat" : "http://127.0.0.1:"+provider.getAddress().getPort()+"/facts");
        properties.add("HK_MEMORY_BASES",AssistantTest::memoryBase);
        properties.add("HK_VISION_BASES",AssistantTest::memoryBase);
        provider.createContext("/demo/api/chat",exchange->{
            try(exchange) {
                var body=json.readTree(exchange.getRequestBody());
                assertNull(exchange.getRequestHeaders().getFirst("Authorization"));
                assertEquals("test-vision",body.path("model").asString());
                var bytes=java.util.Base64.getDecoder().decode(body.at("/messages/1/images/0").asString());
                var picture=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
                String content="{\"items\":[{\"name\":\"pear\",\"quantity\":3}]}";
                if(picture.getWidth()==384) {
                    var colors=new java.util.ArrayList<String>();
                    for(int x:new int[]{64,192,320}) {
                        var c=new java.awt.Color(picture.getRGB(x,64));
                        colors.add(c.getBlue()>120?"blue":c.getGreen()<120?"red":c.getRed()>120?"yellow":"green");
                    }
                    content=String.join(" ",colors);
                }
                var response=json.writeValueAsBytes(java.util.Map.of("message",java.util.Map.of("content",content)));
                exchange.sendResponseHeaders(200,response.length);
                exchange.getResponseBody().write(response);
            }
        });
        provider.createContext("/demo/",exchange->{
            try(exchange) {
                String path=exchange.getRequestURI().getPath();
                String out=switch(path) {
                    case "/demo/api/tags" -> "{\"models\":[{\"name\":\"demo-model\"}]}";
                    case "/demo/models" -> "{\"data\":[{\"id\":\"demo-cloud\"}]}";
                    case "/demo/api/embed" -> "{\"embeddings\":[[1,2]]}";
                    case "/demo/embeddings" -> "{\"data\":[{\"index\":0,\"embedding\":[1,2,3]}]}";
                    case "/demo/chat/completions" -> json.writeValueAsString(java.util.Map.of("choices",java.util.List.of(
                        java.util.Map.of("message",java.util.Map.of("content","{\"category\":\"skip\"}")))));
                    default -> "{}";
                };
                byte[] data=out.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200,data.length);
                exchange.getResponseBody().write(data);
            }
        });
        provider.start();
        properties.add("AI_ENDPOINT", () -> "http://127.0.0.1:" + provider.getAddress().getPort() + "/chat");
    }

    @AfterAll static void stop() { provider.stop(0); }

    @Autowired com.housekeeper.services.UserService users;

    private JsonNode registerMember(String credentials) throws Exception {
        var registered=call("POST","auth/register",credentials,201);
        assertEquals("USER",registered.path("role").asString());
        users.assignRole(0,registered.path("id").asLong(),"MEMBER");
        return registered;
    }

    private JsonNode call(String method, String path, String data, int status) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/" + path))
                .header("Content-Type","application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(data)).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), path + " " + response.body());
        return json.readTree(response.body());
    }

    private static final String first = """
        {"username":"alice","password":"Test-pass1","role":"ADMIN"}
        """;
    private static final String config = """
        {"key":"test-secret","context":2048,"rounds":1,"temperature":0.4}
        """;
    private static final String chat = """
        {"question":"牛奶在哪","inventory":true,"history":[
           {"question":"old","answer":"old answer"},{"question":"hello","answer":"hi"}]}
        """;

    private void checkStream(String question) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/assistant/chat"))
                .header("Content-Type","application/json").header("X-Chat-Stream","true")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                        java.util.Map.of("question", question, "debug",true, "inventory", false, "history", java.util.List.of())))).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofLines());
        assertEquals(200, response.statusCode());
        try (var lines = response.body()) {
            var events = lines.iterator();
            assertEquals("厨", json.readTree(events.next()).get("delta").asString());
            firstToken.countDown();
            if (question.equals("disconnect")) {
                assertTrue(json.readTree(events.next()).get("error").asBoolean());
            } else {
                assertEquals("房", json.readTree(events.next()).get("delta").asString());
                var done = json.readTree(events.next()).get("done");
                assertEquals("厨房", done.get("answer").asString());
                assertEquals(42, done.at("/usage/total").asInt());
                assertTrue(done.at("/audit/firstMs").isNumber());
                assertEquals(42,done.at("/audit/calls/0/usage/total").asInt());
                assertFalse(done.toString().contains("test-secret"));
            }
            assertFalse(events.hasNext());
        }
    }

    private static final String memories="assistant/memories?provider=custom";
    private JsonNode awaitFacts() throws Exception {
        long end=System.nanoTime()+java.time.Duration.ofSeconds(80).toNanos();
        do {
            var list=call("GET",memories,"",200);
            if (!list.toString().contains("\"pending\"")) return list;
            Thread.sleep(250);
        } while(System.nanoTime()<end);
        throw new AssertionError("Extraction timed out");
    }

    @Test void photoRelayIsPrivateAndSingleUse() throws Exception {
        String path="assistant/photo/";
        String me=first.replace("alice","relayuser");
        var user=call("POST","auth/register",me,201);
        call("POST",path+"start","{}",403);
        users.assignRole(0,user.path("id").asLong(),"MEMBER");
        String ticket=call("POST",path+"start","{}",200).toString();
        String upload=ticket.replace("}",",\"image\":\"/9j/AA==\"}");
        assertFalse(call("POST",path+"receive",ticket,200).has("image"));
        registerMember(first.replace("alice","relayother"));
        call("POST",path+"upload",upload,410);
        call("POST",path+"receive",ticket,410);
        call("POST","auth/login",me,200);
        call("POST",path+"upload",upload,204);
        call("POST",path+"upload",upload,410);
        assertEquals("/9j/AA==",call("POST",path+"receive",ticket,200).path("image").asString());
        call("POST",path+"receive",ticket,410);
        ticket=call("POST",path+"start","{}",200).toString();
        call("POST",path+"cancel",ticket,204);
        call("POST",path+"receive",ticket,410);
    }

    @Test void scanOnlyProducesReviewableDrafts() throws Exception {
        String path="assistant/scan";
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(12,12,1),"jpeg",bytes);
        String image=java.util.Base64.getEncoder().encodeToString(bytes.toByteArray());
        String input="{\"mode\":\"RECEIPT\",\"provider\":\"custom\",\"model\":\"test\",\"language\":\"en\",\"image\":\""+image+"\"}";
        var user=call("POST","auth/register",first.replace("alice","scantester"),201);
        call("POST",path,input,403);
        users.assignRole(0,user.path("id").asLong(),"MEMBER");
        var saved=call("PUT","assistant/settings",config,200);
        String body=input.replace("\"test\"","\""+saved.path("model").asString()+"\"");
        call("POST",path,body.replace(image,"bad"),400);
        call("POST",path,body.replace("\"custom\"","\"other\""),409);
        for(String mode:java.util.List.of("RECEIPT","OBJECTS")) {
            var drafts=call("POST",path,body.replace("RECEIPT",mode),200);
            assertEquals(2,drafts.size());
            assertFalse(drafts.get(0).has("roomId"));
            assertTrue(drafts.get(0).path("expiresOn").isNull() || !drafts.get(0).has("expiresOn"));
            assertEquals("2030-01-15",drafts.get(1).path("expiresOn").asString());
            assertFalse(sent.get().has("tools"));
        }
        assertEquals(0,call("GET","items","",200).size());
        call("POST","items/batch","{\"items\":[{\"name\":\"Milk\",\"quantity\":2}]}",400);
    }

    @Test void separateVisionSettings() throws Exception {
        String path="assistant/settings/vision";
        var user=call("POST","auth/register",first.replace("alice","visiontester"),201);
        call("GET",path,"",403);
        users.assignRole(0,user.path("id").asLong(),"MEMBER");
        var main=call("PUT","assistant/settings",config,200);
        assertEquals("FOLLOW",call("GET",path,"",200).path("mode").asString());
        String input=json.writeValueAsString(java.util.Map.of("mode","OLLAMA","destination",memoryBase(),
            "model","test-vision","revision",0));
        call("PUT",path,input.replace(memoryBase(),"http://invalid.example"),400);
        String listing=input.replace("test-vision","");
        assertEquals("demo-model",call("POST",path+"/models",listing,200).get(0).asString());
        assertEquals("demo-cloud",call("POST",path+"/models",listing.replace("OLLAMA","OPENAI"),200).get(0).asString());
        call("POST",path+"/models",listing.replace(memoryBase(),"http://invalid.example"),400);
        call("POST",path+"/test",input,200);
        assertEquals("FOLLOW",call("GET",path,"",200).path("mode").asString());
        var view=call("PUT",path,input,200);
        assertEquals("test-vision",view.path("model").asString());
        call("POST",path+"/models",listing,409);
        assertEquals(main.path("model"),call("GET","assistant/settings","",200).path("model"));
        call("PUT",path,input,409);
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(10,10,1),"jpeg",bytes);
        var scan=json.writeValueAsString(java.util.Map.of("mode","RECEIPT","provider","vision-ollama",
            "language","en","model","test-vision","revision",1,"image",java.util.Base64.getEncoder().encodeToString(bytes.toByteArray())));
        assertEquals("pear",call("POST","assistant/scan",scan,200).get(0).path("name").asString());
        String cloud=json.writeValueAsString(java.util.Map.of("mode","OPENAI","destination","https://api.deepseek.com",
            "model","deepseek-flash","key","sample-only","revision",1));
        call("PUT",path,cloud.replace("deepseek-flash","deepseek-v4-pro"),400);
        var result=call("PUT",path,cloud,200);
        assertTrue(result.path("hasKey").asBoolean());
        assertFalse(result.toString().contains("sample-only"));
        call("POST","assistant/scan",scan,409);
        String follow=json.writeValueAsString(java.util.Map.of("mode","FOLLOW","destination","","model","","revision",2));
        assertEquals(main.path("model"),call("PUT",path,follow,200).path("model"));
        var pinned=json.writeValueAsString(java.util.Map.of("mode","PROFILE","destination","custom",
            "model",main.path("model").asString(),"revision",3));
        assertTrue(call("PUT",path,pinned,200).path("ready").asBoolean());
        call("POST","assistant/scan",scan,409);
        registerMember(first.replace("alice","othervision"));
        assertEquals(0,call("GET",path,"",200).path("revision").asInt());
    }

    @Test void optInAndLegacyImport() throws Exception {
        long owner=registerMember(first.replace("alice","legacyowner")).get("id").asLong();
        String path="assistant/sessions";
        String id=call("POST",path,"{\"provider\":\"custom\"}",201).get("id").asString();
        String turns="""
                [{"question":"我喜欢喝普通牛奶","answer":"ok","inventory":false}]
                """;
        call("PUT",path+"/"+id,"{\"revision\":0,\"extract\":false,\"turns\":"+turns+"}",204);
        String migrate="assistant/memories/import?provider=custom";
        assertEquals(0,call("POST",migrate,"{}",200).asInt());
        db.update("INSERT INTO assistant_sessions(id,owner_id,provider,turns) VALUES(?,?,?,?)",
                java.util.UUID.randomUUID().toString(),owner,"custom",turns);
        assertEquals(1,call("POST",migrate,"{}",200).asInt());
        assertEquals(0,call("POST",migrate,"{}",200).asInt());
        assertEquals("active",awaitFacts().at("/0/state").asString());
    }

    @Test void managedMemory() throws Exception {
        registerMember(first.replace("alice","factowner"));
        String path="assistant/sessions";
        String session=path+"/"+call("POST",path,"{\"provider\":\"custom\"}",201).get("id").asString();
        String update="""
                {"revision":0,"extract":true,"turns":[
                {"question":"我喜欢喝普通牛奶","answer":"ok","inventory":false},
                {"question":"今天临时买一瓶牛奶","answer":"ok","inventory":false},
                {"question":"我现在只喝无乳糖牛奶，不喝普通牛奶了","answer":"ok","inventory":false}]}
                """;
        call("PUT",session,update,204);
        var rows=awaitFacts();
        assertEquals(2,rows.size(),rows.toString());
        assertEquals("active",rows.at("/0/state").asString());
        assertTrue(rows.at("/0/text").asString().contains("无乳糖"));
        assertEquals("replaced",rows.at("/1/state").asString());
        String endpoint="assistant/memories/"+rows.at("/0/id").asLong()+"?provider=custom";
        call("PUT",endpoint,"{\"action\":\"edit\",\"text\":\"只喝无乳糖牛奶\",\"version\":0}",204);
        call("PUT",endpoint,"{\"action\":\"pause\",\"version\":0}",409);
        call("PUT",endpoint,"{\"action\":\"pause\",\"version\":1}",204);
        assertEquals("paused",awaitFacts().at("/0/state").asString());
        assertTrue(call("GET","assistant/memories?provider=qwen","",200).isEmpty());
        registerMember(first.replace("alice","factguest"));
        assertTrue(awaitFacts().isEmpty());
        call("PUT",endpoint,"{\"action\":\"forget\",\"version\":2}",404);
        call("POST","auth/login",first.replace("alice","factowner"),200);
        call("PUT",endpoint,"{\"action\":\"resume\",\"version\":2}",204);
        call("PUT",endpoint,"{\"action\":\"forget\",\"version\":3}",204);
        call("PUT",session,update.replace("revision\":0","revision\":1"),204);
        assertEquals(0,call("POST","assistant/memories/import?provider=custom","{}",200).asInt());
        assertEquals("replaced",awaitFacts().at("/0/state").asString());
        call("DELETE",session+"?forgetMemories=true","",204);
        assertTrue(awaitFacts().isEmpty());
        String manual="""
                {"category":"preference","subject":"饮料","text":"我喜欢无糖茶","inventory":false}
                """;
        call("POST",memories,manual.replace("无糖茶","").replace("我喜欢",""),400);
        call("POST",memories,manual,201);
        var added=awaitFacts().get(0);
        assertTrue(added.path("manual").asBoolean());
        assertTrue(added.path("sessionId").isNull());
        String item="assistant/memories/"+added.path("id").asLong()+"?provider=custom";
        call("PUT",item,"{\"action\":\"edit\",\"version\":0,\"text\":\"只喝茶\"}",204);
        assertEquals("只喝茶",awaitFacts().at("/0/text").asString());
        call("PUT",item,"{\"action\":\"forget\",\"version\":1}",204);
        assertTrue(awaitFacts().isEmpty());
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="test.localOllama",matches="true")
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="HK_TEST_VECTOR_URL",matches=".+")
    void localRecall() throws Exception {
        registerMember(first.replace("alice","realvector"));
        call("PUT","assistant/settings",config,200);
        String path = "assistant/sessions";
        String id = call("POST",path,"{\"provider\":\"custom\"}",201).get("id").asString();
        call("PUT",path+"/"+id,"""
                {"revision":0,"extract":true,"turns":[{"question":"我买奶喜欢小包装，大盒的喝不完","answer":"ok","inventory":false},
                {"question":"我家的备用电池都放在书房第二个抽屉","answer":"ok","inventory":false}]}
                """,204);
        assertEquals(2,awaitFacts().size());
        String query = """
                {"question":"帮我买牛奶，应该选什么规格？","inventory":false,"memory":true,"history":[]}
                """;
        var reply = call("POST","assistant/chat",query,200);
        assertEquals(1,reply.at("/recall/hits").size(),reply.toString());
        assertTrue(sent.get().toString().contains("小包装"));
        assertFalse(sent.get().toString().contains("电池"));
        var saved=awaitFacts();
        String key="fact-"+saved.at("/0/id").asLong();
        assertEquals(1,vectorCount(key));
        call("DELETE",path+"/"+id,"",204);
        assertEquals(2,awaitFacts().size());
        assertTrue(awaitFacts().at("/0/sessionId").isNull());
        assertEquals(1,vectorCount(key));
        assertEquals(1,call("POST","assistant/chat",query,200).at("/recall/hits").size());
    }

    private int vectorCount(String id) throws Exception {
        try (var db = java.sql.DriverManager.getConnection(System.getenv("HK_TEST_VECTOR_URL"),"hk_vector",
                System.getenv("HK_TEST_VECTOR_PASSWORD"));
             var query = db.prepareStatement("SELECT count(*) FROM chat_vectors WHERE session_id=?")) {
            query.setString(1,id);
            try (var rows = query.executeQuery()) { rows.next(); return rows.getInt(1); }
        }
    }

    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="HK_TEST_VECTOR_URL",matches=".+")
    @Test void vectorRecall() throws Exception {
        String path = "assistant/sessions";
        registerMember(first.replace("alice","memoryowner"));
        call("PUT","assistant/settings",config,200);
        String id = call("POST",path,"{\"provider\":\"custom\"}",201).get("id").asString();
        String url = path + "/" + id;
        String update = """
                {"revision":0,"extract":true,"turns":[{"question":"我只买小盒牛奶","answer":"never-index-this","inventory":true},
                {"question":"电池在书房","answer":"ok","inventory":false}]}
                """;
        call("PUT",url,update,204);
        assertEquals(2,awaitFacts().size());
        String query = """
                {"question":"买什么牛奶","inventory":true,"memory":true,"history":[]}
                """;
        String api = "assistant/chat";
        String unrelated = call("POST",path,"{\"provider\":\"openai\"}",201).get("id").asString();
        call("PUT",path+"/"+unrelated,update.replace("我只买小盒牛奶","其他服务商牛奶"),204);
        assertTrue(call("POST",api,query.replace("true","false"),200).path("recall").isNull());
        assertTrue(call("POST",api,query.replaceFirst("true","false"),200).at("/recall/hits").isEmpty());
        for (int i=0;i<2;i++) {
            var reply = call("POST",api,query,200);
            assertEquals(id,reply.at("/recall/hits/0/sessionId").asString(),reply.toString());
            assertTrue(sent.get().toString().contains("我只买小盒牛奶"));
            assertFalse(sent.get().toString().contains("never-index-this"));
            assertFalse(sent.get().toString().contains("其他服务商牛奶"));
        }
        var trace = call("POST",api,query.replace("\"memory\":true","\"memory\":true,\"debug\":true"),200).path("audit");
        assertEquals(2,trace.path("eligible").asInt());
        assertTrue(trace.path("candidates").toString().contains("threshold"));
        assertTrue(trace.path("candidates").toString().contains("included"));
        assertTrue(trace.path("embedMs").isNumber());
        assertFalse(trace.toString().contains("电池在书房"));
        String policy="""
                {"threshold":0.0,"topK":1,"memoryPct":20,"summaryPct":10,"replyPct":25}
                """;
        String trial="""
                {"question":"买什么牛奶","inventory":true,"policy":%s}
                """;
        String test="assistant/context/test?provider=custom";
        String save="assistant/context?provider=custom";
        var previous=sent.get();
        var probe=call("POST",test,trial.formatted(policy),200);
        assertSame(previous,sent.get());
        assertEquals("我只买小盒牛奶",probe.at("/candidates/0/text").asString());
        assertEquals("rank",probe.at("/candidates/1/reason").asString());
        assertEquals(512,probe.get("replyReserve").asInt());
        assertTrue(probe.at("/tokens/tools").asInt()>0);
        assertEquals(3,call("GET","assistant/settings","",200).at("/policy/topK").asInt());
        assertFalse(call("POST",test,trial.formatted(policy).replace("true","false"),200).toString().contains("我只买小盒牛奶"));
        call("PUT",save,policy.replace(":1,",":21,"),400);
        call("PUT",save,policy.replace("0.0","1.1"),400);
        call("PUT",save,policy.replace(":20,",":40,").replace(":25}",":45}"),400);
        call("PUT",save.replace("custom","openai"),policy,409);
        String both=policy.replace(":1,",":2,");
        call("PUT",save,both,200);
        assertEquals(2,call("GET","assistant/settings","",200).at("/policy/topK").asInt());
        assertEquals(2,call("POST",api,query,200).at("/recall/hits").size());
        call("PUT",save,policy.replace(":20,",":0,"),200);
        var trimmed=call("POST",api,query.replace("\"memory\":true","\"memory\":true,\"debug\":true"),200);
        assertTrue(trimmed.at("/recall/hits").isEmpty());
        assertTrue(trimmed.at("/audit/candidates").toString().contains("budget"));
        assertEquals(512,trimmed.at("/audit/replyReserve").asInt());
        call("PUT",save,policy,200);

        assertTrue(call("POST",api,query.replace("买什么牛奶","offline"),200).at("/recall/unavailable").asBoolean());
        registerMember(first.replace("alice","memoryother"));
        assertEquals(3,call("GET","assistant/settings","",200).at("/policy/topK").asInt());
        call("PUT","assistant/settings",config,200);
        assertTrue(call("POST",api,query,200).at("/recall/hits").isEmpty());
        call("POST","auth/login",first.replace("alice","memoryowner"),200);
        assertEquals(2,call("GET",url+"/memory-count","",200).asInt());
        var retained=awaitFacts();
        String key="fact-"+retained.at("/0/id").asLong();
        assertEquals(1,vectorCount(key));
        call("DELETE",url,"",204);
        assertEquals(1,vectorCount(key));
        assertFalse(call("POST",api,query,200).at("/recall/hits").isEmpty());
        for(var fact:retained) {
            call("PUT","assistant/memories/"+fact.path("id").asLong()+"?provider=custom",
                    "{\"action\":\"forget\",\"version\":0}",204);
        }
        assertEquals(0,vectorCount(key));
        assertTrue(call("POST",api,query,200).at("/recall/hits").isEmpty());
        var next=call("POST",path,"{\"provider\":\"custom\"}",201).get("id").asString();
        call("PUT",path+"/"+next,update,204);
        key="fact-"+awaitFacts().at("/0/id").asLong();
        call("POST",api,query,200);
        assertEquals(1,vectorCount(key));
        call("DELETE",path+"/"+next+"?forgetMemories=true","",204);
        assertEquals(0,vectorCount(key));
        assertTrue(awaitFacts().isEmpty());
        var clear=path+"/"+call("POST",path,"{\"provider\":\"custom\"}",201).get("id").asString();
        call("PUT",clear,update,204);
        assertEquals(2,awaitFacts().size());
        call("PUT",clear,"{\"revision\":1,\"turns\":[]}",204);
        assertEquals(2,awaitFacts().size());
        assertFalse(call("POST",api,query,200).at("/recall/hits").isEmpty());
    }

    @Test void presetLibrary() throws Exception {
        registerMember(first.replace("alice","presetowner"));
        call("PUT","assistant/settings",config,200);
        String root="assistant/presets",query="?provider=custom";
        call("PUT","assistant/prompts"+query,"""
                {"revision":0,"current":{"chat":"沿用原文","stock":"位置","summary":"数量","fact":"偏好"}}
                """,200);
        var initial=call("GET",root+query,"",200);
        var base=initial.at("/book/presets/0");
        assertEquals("沿用原文",base.at("/groups/0/entries/0/text").asString());
        String preset="""
                {"id":"second","name":"小拾","groups":[{"name":"规则","enabled":true,"entries":[
                  {"title":"角色","task":"chat","text":"我是{{assistant.name}}，用户{{user.name}}。称呼{{user.nickname}}。","enabled":true,"trigger":"always","keywords":""},
                  {"title":"数量","task":"stock","text":"库存={{inventory.count}}","enabled":true,"trigger":"always","keywords":""},
                  {"title":"位置","task":"chat","text":"区域={{room.count}}","enabled":true,"trigger":"always","keywords":""},
                  {"title":"提醒","task":"chat","text":"检查数量","enabled":true,"trigger":"keyword","keywords":"牛奶,咖啡"},
                  {"title":"停用","task":"chat","text":"不会出现","enabled":false,"trigger":"always","keywords":""}
                ]}]}
                """;
        String book=json.writeValueAsString(java.util.Map.of("revision",1,"defaultId","base","presets",java.util.List.of(base,json.readTree(preset))));
        call("PUT",root+query,book,200);
        call("PUT",root+query,book,409);
        String session=call("POST","assistant/sessions","{\"provider\":\"custom\"}",201).get("id").asString();
        String link=json.writeValueAsString(java.util.Map.of("session",session,"id","second"));
        call("PUT",root+"/binding"+query,link,200);
        String request=chat.replace("true","false").replaceFirst("\\{","{\"sessionId\":\""+session+"\",");
        call("POST","assistant/chat",request,200);
        String system=sent.get().at("/messages/0/content").asString();
        assertTrue(system.contains("我是小拾，用户presetowner。称呼presetowner。") && system.contains("检查数量"));
        assertFalse(system.contains("库存=") || system.contains("区域=") || system.contains("不会出现"));
        String trial="{\"question\":\"牛奶在哪\",\"preset\":"+preset+"}";
        var preview=call("POST",root+"/preview"+query,trial,200);
        assertEquals(system,preview.at("/messages/0/content").asString());
        assertTrue(preview.at("/tokens/system").asInt()>0);
        String profile="""
                {"version":0,"nickname":"小禾{{model}}","interests":["private-interest"],"avatar":null}
                """;
        call("PUT","profile",profile,200);
        call("POST","assistant/chat",request,200);
        system=sent.get().at("/messages/0/content").asString();
        assertTrue(system.contains("用户presetowner。称呼小禾{{model}}。"));
        assertFalse(system.contains("private-interest"));
        assertEquals(system,call("POST",root+"/preview"+query,trial,200).at("/messages/0/content").asString());
        call("PUT","profile",profile.replace(":0,",":1,").replace("小禾{{model}}",""),200);
        assertTrue(call("POST",root+"/preview"+query,trial,200).at("/messages/0/content")
                .asString().contains("称呼presetowner。"));
        preview=call("POST",root+"/preview"+query,trial.replace("牛奶在哪","你好").replaceFirst("\\{","{\"inventory\":true,"),200);
        system=preview.at("/messages/0/content").asString();
        assertTrue(system.contains("库存=0") && system.contains("区域=0") && !system.contains("检查数量"));
        var batch=trial.replace("牛奶在哪","入库牛奶和鸡蛋").replace("\"keyword\"","\"batch\"")
                .replaceFirst("\\{","{\"inventory\":true,");
        assertTrue(call("POST",root+"/preview"+query,batch,200).at("/messages/0/content").asString().contains("检查数量"));
        assertFalse(call("POST",root+"/preview"+query,batch.replace("和鸡蛋",""),200).at("/messages/0/content").asString().contains("检查数量"));
        registerMember(first.replace("alice","presetguest"));
        call("PUT","assistant/settings",config,200);
        assertTrue(call("POST",root+"/preview"+query,trial,200).at("/messages/0/content")
                .asString().contains("称呼presetguest。"));
        call("POST","assistant/chat",request,404);
        call("GET",root+"/binding"+query+"&session="+session,"",404);
        call("POST","auth/login",first.replace("alice","presetowner"),200);
        call("PUT",root+query,json.writeValueAsString(java.util.Map.of("revision",2,"defaultId","base","presets",java.util.List.of(base))),200);
        assertEquals("",call("GET",root+"/binding"+query+"&session="+session,"",200).path("selected").asString());
        call("POST","assistant/chat",request,200);
        assertTrue(sent.get().at("/messages/0/content").asString().contains("沿用原文"));
    }

    @Test void customPrompts() throws Exception {
        registerMember(first.replace("alice","promptowner"));
        call("PUT","assistant/settings",config,200);
        String url="assistant/prompts?provider=custom";
        var original=call("GET",url,"",200);
        String body="""
                {"revision":0,"current":{"chat":"回答要简短","stock":"按分区展示","summary":"注明待办","fact":"关注偏好"}}
                """;
        call("PUT",url,body.replace("关注偏好"," "),400);
        call("PUT",url,body,200);
        call("PUT",url,body,409);
        assertEquals("注明待办",call("GET",url,"",200).at("/current/summary").asString());
        call("POST","assistant/chat",chat.replace("true","false"),200);
        String prompt=sent.get().at("/messages/0/content").asString();
        assertTrue(prompt.contains("回答要简短") && prompt.contains("No inventory access"));
        assertFalse(prompt.contains("按分区展示"));
        call("POST","assistant/chat",chat,200);
        prompt=sent.get().at("/messages/0/content").asString();
        assertTrue(prompt.contains("按分区展示") && prompt.contains("UI asks for confirmation"));
        registerMember(first.replace("alice","promptguest"));
        assertEquals(original,call("GET",url,"",200));
        call("POST","auth/login",first.replace("alice","promptowner"),200);
        var reset=call("PUT",url,json.writeValueAsString(java.util.Map.of("revision",1,"current",original.get("defaults"))),200);
        assertEquals(original.get("defaults"),reset.get("current"));
    }

    @Test void sessionLifecycle() throws Exception {
        String path = "assistant/sessions";
        String list = path + "?provider=openai";
        call("GET", list, "", 401);
        registerMember(first.replace("alice","chatowner"));
        String id = call("POST",path,"{\"provider\":\"openai\"}",201).get("id").asString();
        String url = path + "/" + id;
        String update = """
                {"revision":0,"turns":[{"question":"你好","answer":"Hello","inventory":false},
                {"question":"继续","answer":"ok","inventory":false,"digest":{"text":"旧对话","covered":1,"inventory":false,"partial":false}}]}
                """;
        call("PUT",url,update,204);
        call("PUT",url,update,409);
        assertEquals("你好", call("GET",list,"",200).at("/0/title").asString());
        assertEquals("旧对话",call("GET",url,"",200).at("/turns/1/digest/text").asString());
        assertEquals("Hello", call("GET",url,"",200).at("/turns/0/answer").asString());
        assertTrue(call("GET",path+"?provider=qwen","",200).isEmpty());
        registerMember(first.replace("alice","chatother"));
        assertTrue(call("GET",list,"",200).isEmpty());
        call("GET",url,"",404);
        call("DELETE",url,"",404);
        call("PUT",url,update.replace("0","1"),409);
        call("POST","auth/login",first.replace("alice","chatowner"),200);
        call("DELETE",url,"",204);
        call("GET",url,"",404);
    }

    @Test void incrementalHistory() throws Exception {
        registerMember(first.replace("alice","incremental"));
        String path="assistant/sessions";
        String id=call("POST",path,"{\"provider\":\"custom\"}",201).get("id").asString();
        String url=path+"/"+id;
        db.update("UPDATE assistant_sessions SET title='original',turns=? WHERE id=?", """
                [{"question":"original","answer":"legacy","inventory":false}]
                """,id);
        assertEquals("legacy",call("GET",url,"",200).at("/turns/0/answer").asString());
        String append="""
                {"revision":0,"from":1,"turns":[{"question":"next","answer":"ok","inventory":false}]}
                """;
        call("PUT",url,append.replace(":1,",":2,"),409);
        call("PUT",url,append,204);
        call("PUT",url,append,409);
        assertEquals("[]",db.queryForObject("SELECT turns FROM assistant_sessions WHERE id=?",String.class,id));
        call("PUT",url,append.replace(":0,",":1,").replace("ok","confirmed"),204);
        var history=call("GET",url,"",200).path("turns");
        assertEquals(2,history.size());
        assertEquals("legacy",history.at("/0/answer").asString());
        assertEquals("confirmed",history.at("/1/answer").asString());
        assertEquals("original",call("GET",path+"?provider=custom","",200).at("/0/title").asString());
        call("DELETE",url,"",204);
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM assistant_turns WHERE session_id=?",Integer.class,id));
    }

    @Test void recipePlugin() throws Exception {
        long owner=registerMember(first.replace("alice","cooktest")).path("id").asLong();
        call("PUT","assistant/settings",config,200);
        String on="{\"enabled\":true,\"topics\":[],\"grants\":[\"INVENTORY_READ\"]}";
        call("PUT","plugins/recipes","{\"enabled\":true,\"topics\":[]}",400);
        call("PUT","plugins/recipes",on,204);
        long room=call("POST","rooms","{\"name\":\"冰箱冷藏室\"}",201).path("id").asLong();
        call("POST","items","{\"name\":\"FreshEgg\",\"roomId\":"+room+"}",201);
        call("POST","items","{\"name\":\"OldEgg\",\"roomId\":"+room+",\"expiresOn\":\"2000-01-01\"}",201);
        call("POST","items","{\"name\":\"OtherShelf\"}",201);
        db.update("INSERT INTO floor_plans(owner_id,name) VALUES(?,'Home')",owner);
        db.update("""
            INSERT INTO floor_plan_elements(floor_plan_id,element_type,label,x,y,width,height,fill_color,border_color,z_index)
            SELECT id,'FURNITURE','Fridge',0,0,120,90,'#ffffff','#eeeeee',1 FROM floor_plans WHERE owner_id=?
            """,owner);
        db.update("INSERT INTO items(owner_id,name) VALUES(?,'FreshCarrot')",owner);
        db.update("""
            INSERT INTO furniture_items(item_id,furniture_id)
            SELECT i.id,e.id FROM items i JOIN floor_plans p ON p.owner_id=i.owner_id
            JOIN floor_plan_elements e ON e.floor_plan_id=p.id WHERE i.owner_id=? AND i.name='FreshCarrot'
            """,owner);
        for(String q:java.util.List.of("帮我推荐菜谱","请根据冰箱库存推荐菜谱，想吃清淡的")) {
            call("POST","assistant/chat",chat.replace("牛奶在哪",q),200);
            String data=sent.get().path("messages").toString();
            assertTrue(data.contains("FreshEgg") && data.contains("FreshCarrot"));
            assertFalse(data.contains("OldEgg") || data.contains("OtherShelf"));
            assertFalse(sent.get().has("tools"));
        }
        String ask=chat.replace("牛奶在哪","帮我推荐菜谱");
        call("POST","assistant/chat",ask.replace("true","false"),200);
        assertFalse(sent.get().toString().contains("FreshEgg"));
        call("PUT","plugins/recipes",on.replace("true","false"),204);
        call("POST","assistant/chat",ask,200);
        assertFalse(sent.get().toString().contains("FreshEgg"));
    }

    @Test void spacePlugin() throws Exception {
        long owner=registerMember(first.replace("alice","spatial")).path("id").asLong();
        call("PUT","assistant/settings",config,200);
        String on="{\"enabled\":true,\"topics\":[],\"grants\":[\"INVENTORY_READ\",\"PLAN_READ\"]}";
        call("PUT","plugins/activity",on,400);
        call("PUT","plugins/space","{\"enabled\":true,\"topics\":[]}",400);
        call("PUT","plugins/space",on.replace("PLAN_READ","EVENT_COUNTS"),400);
        call("PUT","plugins/space",on.replaceFirst("\\{","{\"options\":{\"mapResults\":11},"),400);
        call("PUT","plugins/space",on.replaceFirst("\\{","{\"options\":{\"other\":1},"),400);
        call("PUT","plugins/space",on,204);
        call("PUT","plugins/space",on.replaceFirst("\\{","{\"revision\":0,"),409);
        long room=call("POST","rooms","{\"name\":\"Kitchen\"}",201).path("id").asLong();
        long item=call("POST","items","{\"name\":\"milk\"}",201).path("id").asLong();
        db.update("INSERT INTO room_items(item_id,room_id) VALUES(?,?)",item,room);
        db.update("INSERT INTO floor_plans(owner_id,name) VALUES(?,'Home')",owner);
        long plan=db.queryForObject("SELECT id FROM floor_plans WHERE owner_id=? AND name='Home'",Long.class,owner);
        db.update("""
            INSERT INTO floor_plan_elements(floor_plan_id,room_id,element_type,x,y,width,height,fill_color,border_color,z_index)
            VALUES(?,?,'ROOM',0,0,120,90,'#ffffff','#eeeeee',1)
            """,plan,room);
        var reply=call("POST","assistant/chat",chat.replace("牛奶在哪","locate"),200);
        assertEquals(1,reply.path("locations").size());
        assertEquals(plan,reply.at("/locations/0/planId").asLong());
        assertEquals("Kitchen",reply.at("/locations/0/room").asString());
        assertEquals("space",sent.get().at("/tools/2/function/name").asString());
        call("POST","items","{\"name\":\"milk elsewhere\"}",201);
        String scoped=chat.replaceFirst("\\{","{\"scope\":{\"kind\":\"room\",\"id\":"+room+"},");
        assertEquals(1,call("POST","assistant/chat",scoped.replace("牛奶在哪","locate"),200).path("locations").size());
        call("POST","assistant/chat",scoped,200);
        assertFalse(sent.get().at("/messages/5/content").asString().contains("elsewhere"));
        call("POST","assistant/chat",scoped.replace("\"inventory\":true","\"inventory\":false"),412);
        call("POST","assistant/chat",scoped.replace("\"id\":"+room,"\"id\":99999999"),412);
        call("POST","assistant/chat",chat.replace("\"inventory\":true","\"inventory\":false"),200);
        assertFalse(sent.get().has("tools"));
        call("PUT","plugins/space",on.replace("true","false"),204);
        call("POST","assistant/chat",scoped,412);
        call("POST","assistant/chat",chat,200);
        assertEquals(2,sent.get().path("tools").size());
    }

    @Test void accountAndChat() throws Exception {
        call("GET","assistant/settings","",401);
        call("POST","assistant/chat",chat,401);
        var user = registerMember(first);
        assertEquals("USER", user.get("role").asString());
        call("POST","auth/register",first,409);
        call("POST","assistant/chat",chat,422);
        call("PUT","assistant/settings",config.replace("0.4","3"),400);
        var saved = call("PUT","assistant/settings",config,200);
        assertTrue(saved.get("hasKey").asBoolean());
        checkStream("stream");
        checkStream("disconnect");
        assertFalse(saved.toString().contains("test-secret"));
        assertNotEquals("test-secret",db.queryForObject("SELECT api_key FROM user_ai_profiles WHERE user_id=?",String.class,user.get("id").asLong()));
        call("POST","auth/logout","{}",204);
        call("GET","auth/me","",401);
        call("POST","auth/login",first.replace("Test-pass1","wrong-password"),401);
        registerMember(first.replace("alice","bob"));
        assertFalse(call("GET","assistant/settings","",200).get("hasKey").asBoolean());
        call("POST","auth/login",first,200);
        assertEquals(2048,call("GET","assistant/settings","",200).get("context").asInt());
        call("PUT","assistant/settings",config.replace("test-secret",""),200);
        call("POST","items","{\"name\":\"milk\"}",201);
        var result = call("POST","assistant/chat",chat,200);
        assertEquals("厨房",result.get("answer").asString());
        assertEquals(170,result.at("/usage/input").asInt());
        assertEquals(28,result.at("/usage/output").asInt());
        assertEquals(198,result.at("/usage/total").asInt());
        assertTrue(result.path("audit").isNull());
        String compression=chat.replace("\"inventory\":true","\"inventory\":false,\"summarize\":true,\"debug\":true");
        var compressed=call("POST","assistant/chat",compression,200);
        assertEquals(1,compressed.at("/digest/added").asInt());
        assertEquals("厨房",compressed.at("/digest/text").asString());
        assertEquals(280,compressed.at("/usage/total").asInt());
        assertTrue(sent.get().at("/messages/1/content").asString().contains("Earlier chat summary"));
        assertEquals("hello",sent.get().at("/messages/2/content").asString());
        assertFalse(sent.get().toString().contains("old answer"));
        assertTrue(compressed.at("/audit/bytes/summary").asInt()>0);
        var fallback=call("POST","assistant/chat",compression.replace("old answer","fail-summary"),200);
        assertTrue(fallback.at("/digest/unavailable").asBoolean());
        assertEquals("厨房",fallback.get("answer").asString());
        assertEquals("hello",sent.get().at("/messages/1/content").asString());
        var reused=call("POST","assistant/chat","""
                {"question":"继续","inventory":false,"summarize":true,"priorSummary":"偏好低糖",
                 "history":[{"question":"hello","answer":"hi"}]}
                """,200);
        assertEquals(0,reused.at("/digest/added").asInt());
        assertEquals(140,reused.at("/usage/total").asInt());
        assertTrue(sent.get().at("/messages/1/content").asString().contains("偏好低糖"));
        assertTrue(result.path("digest").isNull());
        String debug=chat.replace("\"inventory\":true","\"inventory\":true,\"debug\":true");
        var audit=call("POST","assistant/chat",debug.replace("牛奶在哪","test-secret password=hidden"),200).path("audit");
        assertFalse(audit.toString().contains("test-secret"));
        assertFalse(audit.toString().contains("hidden"));
        assertFalse(sent.get().has("debug"));
        assertEquals(1,audit.get("historyUsed").asInt());
        assertEquals(2,audit.get("historySent").asInt());
        assertEquals(3,audit.get("calls").size());
        assertEquals("inventory",audit.at("/calls/1/kind").asString());
        assertEquals(198,audit.at("/usage/total").asInt());
        assertEquals("tool",audit.at("/messages/5/role").asString());
        assertTrue(audit.at("/bytes/tools").asInt()>0);
        var messages = sent.get().get("messages");
        assertEquals(6,messages.size());
        assertFalse(messages.get(0).get("content").asString().contains("milk"));
        assertTrue(messages.get(5).get("content").asString().contains("milk"));
        assertEquals("hello",messages.get(1).get("content").asString());
        var suggested = call("POST","assistant/chat",debug.replace("牛奶在哪","update"),200);
        assertEquals("propose",suggested.at("/audit/calls/3/kind").asString());
        assertFalse(suggested.at("/usage/total").isNumber());
        var proposal = suggested.get("proposal");
        assertEquals(3,proposal.get("change").get("quantity").asInt());
        assertEquals(1,call("GET","items/"+proposal.get("before").get("id").asLong(),"",200).get("quantity").asInt());
        long kitchen = call("POST","rooms","{\"name\":\"厨房\"}",201).get("id").asLong();
        var draft = call("POST","assistant/chat",debug.replace("牛奶在哪","stock"),200);
        assertEquals(kitchen,draft.at("/proposal/change/roomId").asLong());
        assertEquals("鸡蛋",draft.at("/proposal/change/name").asString());
        assertEquals(6,draft.at("/proposal/change/quantity").asInt());
        assertEquals(0,call("GET","items?roomId="+kitchen,"",200).size());
        var batch = call("POST","assistant/chat",debug.replace("牛奶在哪","stockBatch"),200);
        assertEquals(2,batch.at("/proposal/change/items").size());
        long study = call("POST","rooms","{\"name\":\"书房\"}",201).get("id").asLong();
        String data = """
                {"items":[{"name":"鸡蛋","quantity":8,"roomId":%d},{"name":"纸巾","quantity":2,"roomId":%d}]}
                """;
        call("POST","items/batch",data.formatted(kitchen,999999999L),404);
        call("POST","items/batch",data.formatted(kitchen,study).replace(":8,",":0,"),400);
        assertEquals(0,call("GET","items?roomId="+kitchen,"",200).size());
        var savedBatch = call("POST","items/batch",data.formatted(kitchen,study),201);
        assertEquals(8,savedBatch.at("/0/quantity").asInt());
        assertEquals(kitchen,savedBatch.at("/0/roomId").asLong());
        assertEquals(study,savedBatch.at("/1/roomId").asLong());
        assertEquals(140,call("POST","assistant/chat",chat.replace("true","false"),200).at("/usage/total").asInt());
        assertFalse(sent.get().has("tools"));
        assertFalse(sent.get().toString().contains("milk"));
        call("PUT","assistant/settings",config.replace("test-secret","invalid"),200);
        call("POST","assistant/chat",chat,403);
        call("PUT","assistant/settings",config.replace("\"key\":\"test-secret\"","\"clearKey\":true"),200);
        call("POST","assistant/chat",chat,422);
        db.update("UPDATE users SET status='DISABLED' WHERE username='alice'");
        call("GET","assistant/settings","",401);
        call("POST","auth/login",first,401);
    }

    private static String memoryBase() {
        return "http://127.0.0.1:"+provider.getAddress().getPort()+"/demo";
    }

    @Test void memoryServices() throws Exception {
        registerMember(first.replace("alice","memroutes"));
        String api="assistant/settings/memory/";
        String input="""
                {"type":"ollama","url":"%s","model":"demo-model","key":"","clearKey":false}
                """.formatted(memoryBase()).strip();
        String remote=input.replace("ollama","openai");
        String test=api+"embed/test?provider=custom";
        call("POST",test,input.replace("/demo","/other"),400);
        call("POST",test,input.replace("/demo","/demo?x=1"),400);
        call("POST",test,input.replace("\"key\":\"\"","\"key\":\"unsafe\""),400);
        assertEquals(2,call("POST",test,input,200).get("dimensions").asInt());
        assertEquals(3,call("POST",test,remote,200).get("dimensions").asInt());
        call("POST",api+"fact/test?provider=custom",remote,200);
        String list=api+"embed/models?provider=custom";
        assertEquals("demo-model",call("POST",list,input,200).at("/models/0").asString());
        assertEquals("demo-cloud",call("POST",list,remote,200).at("/models/0").asString());
        String secure=remote.replace(memoryBase(),"https://api.openai.com/v1")
                .replace("\"key\":\"\"","\"key\":\"memory-test-secret\"");
        String body=config.strip().replace("}",",\"services\":{\"embed\":"+secure+",\"fact\":"+input+"}}");
        String settings="assistant/settings";
        var saved=call("PUT",settings,body,200);
        assertFalse(saved.toString().contains("memory-test-secret"));
        assertTrue(saved.at("/providers/0/services/embed/hasKey").asBoolean());
        assertFalse(db.queryForObject("SELECT secret FROM assistant_memory_services WHERE task_kind='embed' AND model='demo-model'",String.class).contains("memory-test-secret"));
        var keep=call("PUT",settings,body.replace("memory-test-secret",""),200);
        assertTrue(keep.at("/providers/0/services/embed/hasKey").asBoolean());
        var change=call("PUT",settings,body.replace(secure,remote),200);
        assertFalse(change.at("/providers/0/services/embed/hasKey").asBoolean());
        registerMember(first.replace("alice","memother"));
        assertTrue(call("GET",settings,"",200).at("/providers/0/services").isEmpty());
    }

    @Test void taskRouting() throws Exception {
        registerMember(first.replace("alice","routing"));
        doAnswer(invocation -> {
            var real=(ModelCatalog.Provider)invocation.callRealMethod();
            return new ModelCatalog.Provider(real.id(), URI.create("http://127.0.0.1:"+
                    provider.getAddress().getPort()+"/chat/"+real.id()),real.models());
        }).when(catalog).require(anyString(),anyString());
        String settings="assistant/settings";
        String body="""
                {"provider":"deepseek","model":"deepseek-v4-pro","key":"deepseek-key",
                 "context":4096,"temperature":0.5,"rounds":1,
                 "tasks":{"summary":"deepseek-flash","inventory":"deepseek-flash",
                          "extraction":"deepseek-flash","embedding":"test-embed"}}
                """;
        call("PUT",settings,body.replace("deepseek-flash","qwen-plus"),400);
        call("PUT",settings,body.replace("test-embed","not-allowed"),400);
        call("PUT",settings,body,200);
        var state=call("GET",settings,"",200);
        assertFalse(state.toString().contains("deepseek-key"));
        for(var option:state.path("providers")) {
            assertEquals(option.get("id").asString().equals("deepseek")?"deepseek-flash":"",
                    option.at("/tasks/summary").asString());
        }
        String debug=chat.replace("\"inventory\":true","\"inventory\":true,\"debug\":true");
        var audit=call("POST","assistant/chat",debug,200).path("audit");
        assertEquals("deepseek-v4-pro",audit.at("/calls/0/model").asString());
        assertEquals("deepseek-flash",audit.at("/calls/2/model").asString());
        assertEquals("deepseek-flash",sent.get().get("model").asString());
        call("GET","assistant/prompts?provider=custom","",409);
        call("PUT","assistant/prompts?provider=deepseek","""
                {"revision":0,"current":{"chat":"简短","stock":"按位置排列","summary":"Summarize earlier chat 提取数量","fact":"重点关注饮料"}}
                """,200);
        summaryInstruction.set(null);
        var compressed=call("POST","assistant/chat",debug.replace("\"inventory\":true",
                "\"inventory\":false,\"summarize\":true,\"memory\":true"),200).path("audit");
        assertTrue(summaryInstruction.get().contains("提取数量"));
        assertEquals("test-embed",compressed.get("embeddingModel").asString());
        assertEquals("deepseek-flash",compressed.at("/calls/0/model").asString());
        assertEquals("deepseek-v4-pro",sent.get().get("model").asString());
        var session=call("POST","assistant/sessions","{\"provider\":\"deepseek\"}",201).get("id").asString();
        call("PUT","assistant/sessions/"+session,"""
                {"revision":0,"extract":true,"turns":[{"question":"偏好测试茶","answer":"ok","inventory":false}]}
                """,204);
        for(int n=0;n<60;n++) {
            var facts=call("GET","assistant/memories?provider=deepseek","",200);
            if(facts.at("/0/state").asString("").equals("active")) {
                assertEquals("deepseek-flash",sent.get().get("model").asString());
                String instruction=sent.get().at("/messages/0/content").asString();
                assertTrue(instruction.contains("重点关注饮料") && instruction.contains("只输出JSON"));
                return;
            }
            Thread.sleep(200);
        }
        fail("Cloud fact extraction did not complete");
    }

    @Test void providerSelection() throws Exception {
        registerMember(first.replace("alice","multi"));
        doAnswer(invocation -> {
            var real = (ModelCatalog.Provider)invocation.callRealMethod();
            var uri = URI.create("http://127.0.0.1:" + provider.getAddress().getPort() + "/chat/" + real.id());
            return new ModelCatalog.Provider(real.id(), uri, real.models());
        }).when(catalog).require(anyString(),anyString());
        var choices = java.util.Map.of("openai","gpt-5-mini","deepseek","deepseek-flash",
                "qwen","qwen-plus","gemini","gemini-helium");
        for (var entry : choices.entrySet()) {
            String name = entry.getKey();
            String data = json.writeValueAsString(java.util.Map.of("provider",name,"model",entry.getValue(),
                    "key",name+"-key","context",4096,"temperature",0.6,"rounds",3));
            var saved = call("PUT","assistant/settings",data,200);
            assertEquals(name,saved.get("provider").asString());
            assertFalse(saved.toString().contains("-key"));
            call("POST","assistant/chat",chat,200);
            assertEquals(entry.getValue(),sent.get().get("model").asString());
            assertEquals(name.equals("qwen") || name.equals("deepseek"),sent.get().has("temperature"));
        }
        String back = """
            {"provider":"deepseek","model":"deepseek-v4-pro","key":"","context":4096,"temperature":0.5,"rounds":3}
            """;
        assertTrue(call("PUT","assistant/settings",back,200).get("hasKey").asBoolean());
        call("POST","assistant/chat",chat,200);
        assertEquals("deepseek-v4-pro",sent.get().get("model").asString());
        call("PUT","assistant/settings",back.replace("deepseek-v4-pro","qwen-plus"),400);
        call("PUT","assistant/settings",back.replace("\"model\"","\"unknown\""),400);
        call("POST","assistant/chat",chat.replace("\"inventory\"","\"provider\":\"qwen\",\"inventory\""),409);
        call("PUT","assistant/settings",back.replace("\"key\":\"\"","\"clearKey\":true"),200);
        call("POST","assistant/chat",chat,422);
        call("PUT","assistant/settings",back.replace("deepseek-v4-pro","qwen-plus").replace("deepseek","qwen"),200);
        call("POST","assistant/chat",chat,200);
    }
    @Test void familyInventoryUsesActorModelAndGuestPermissions() throws Exception {
        String guest=first.replace("alice","ai-relative");
        var user=registerMember(guest);
        call("POST","items","{\"name\":\"private milk\"}",201);
        call("PUT","assistant/settings",config,200);
        call("POST","auth/register",first.replace("alice","ai-house"),201);
        call("POST","items","{\"name\":\"shared milk\"}",201);
        call("POST","family/invitations","{\"username\":\"ai-relative\",\"role\":\"GUEST\"}",204);
        call("POST","auth/login",guest,200);
        String id=call("GET","family","",200).path("received").get(0).path("id").asString();
        call("POST","family/invitations/"+id+"/accept","",204);
        call("POST","assistant/chat",chat,200);
        String result=sent.get().at("/messages/5/content").asString();
        assertTrue(result.contains("shared milk"));
        assertFalse(result.contains("private milk"));
        assertFalse(sent.get().path("tools").toString().contains("\"propose\""));
        call("DELETE","family/members/"+user.path("id").asLong(),"",204);
        call("POST","assistant/chat",chat,200);
        assertTrue(sent.get().at("/messages/5/content").asString().contains("private milk"));
    }
}
