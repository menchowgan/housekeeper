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
    private static final AtomicReference<JsonNode> sent = new AtomicReference<>();
    private static HttpServer provider;
    @Autowired JdbcTemplate db;
    @MockitoSpyBean ModelCatalog catalog;
    @Value("${local.server.port}") int port;
    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();

    @DynamicPropertySource
    static void setup(DynamicPropertyRegistry properties) throws Exception {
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
                if (sent.get().has("tools") && messages.size()==4 && path.equals("/chat")) {
                    assertFalse(messages.toString().contains("milk"));
                    response = json.writeValueAsBytes(java.util.Map.of("usage",java.util.Map.of("prompt_tokens",50,"completion_tokens",8),"choices",java.util.List.of(java.util.Map.of(
                        "message",java.util.Map.of("role","assistant","tool_calls",java.util.List.of(java.util.Map.of(
                            "id","a","type","function","function",java.util.Map.of("name","inventory","arguments",
                            "{\"query\":\"search\",\"keyword\":\"milk\"}"))))))));
                }
                if (messages.size()==6 && messages.get(3).path("content").asString().equals("update")) {
                    long id = json.readTree(messages.get(5).get("content").asString()).get("results").get(0).get("id").asLong();
                    response = json.writeValueAsBytes(java.util.Map.of("choices",java.util.List.of(java.util.Map.of(
                        "message",java.util.Map.of("tool_calls",java.util.List.of(java.util.Map.of(
                            "function",java.util.Map.of("name","propose","arguments",
                            json.writeValueAsString(java.util.Map.of("action","update","id",id,"quantity",3))))))))));
                }
                exchange.sendResponseHeaders(valid ? 200 : 401, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        provider.start();
        properties.add("AI_ENDPOINT", () -> "http://127.0.0.1:" + provider.getAddress().getPort() + "/chat");
    }

    @AfterAll static void stop() { provider.stop(0); }

    private JsonNode call(String method, String path, String data, int status) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/" + path))
                .header("Content-Type","application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(data)).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), path + " " + response.body());
        return json.readTree(response.body());
    }

    private static final String first = """
        {"username":"alice","password":"test-pass","role":"ADMIN"}
        """;
    private static final String config = """
        {"key":"test-secret","context":2048,"rounds":1,"temperature":0.4}
        """;
    private static final String chat = """
        {"question":"牛奶在哪","inventory":true,"history":[
           {"question":"old","answer":"old answer"},{"question":"hello","answer":"hi"}]}
        """;

    @Test void accountAndChat() throws Exception {
        call("GET","assistant/settings","",401);
        call("POST","assistant/chat",chat,401);
        var user = call("POST","auth/register",first,201);
        assertEquals("USER", user.get("role").asString());
        call("POST","auth/register",first,409);
        call("POST","assistant/chat",chat,422);
        call("PUT","assistant/settings",config.replace("0.4","3"),400);
        var saved = call("PUT","assistant/settings",config,200);
        assertTrue(saved.get("hasKey").asBoolean());
        assertFalse(saved.toString().contains("test-secret"));
        assertNotEquals("test-secret",db.queryForObject("SELECT api_key FROM user_ai_profiles WHERE user_id=?",String.class,user.get("id").asLong()));
        call("POST","auth/logout","{}",204);
        call("GET","auth/me","",401);
        call("POST","auth/login",first.replace("test-pass","wrong-password"),401);
        call("POST","auth/register",first.replace("alice","bob"),201);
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
        var messages = sent.get().get("messages");
        assertEquals(6,messages.size());
        assertFalse(messages.get(0).get("content").asString().contains("milk"));
        assertTrue(messages.get(5).get("content").asString().contains("milk"));
        assertEquals("hello",messages.get(1).get("content").asString());
        var suggested = call("POST","assistant/chat",chat.replace("牛奶在哪","update"),200);
        assertFalse(suggested.at("/usage/total").isNumber());
        var proposal = suggested.get("proposal");
        assertEquals(3,proposal.get("change").get("quantity").asInt());
        assertEquals(1,call("GET","items/"+proposal.get("before").get("id").asLong(),"",200).get("quantity").asInt());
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

    @Test void providerSelection() throws Exception {
        call("POST","auth/register",first.replace("alice","multi"),201);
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
}
