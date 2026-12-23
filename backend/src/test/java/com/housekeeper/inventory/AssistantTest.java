package com.housekeeper.inventory;

import static org.junit.jupiter.api.Assertions.*;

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
    @Value("${local.server.port}") int port;
    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();

    @DynamicPropertySource
    static void setup(DynamicPropertyRegistry properties) throws Exception {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/chat", exchange -> {
            try (exchange) {
                sent.set(json.readTree(exchange.getRequestBody()));
                boolean valid = "Bearer test-secret".equals(exchange.getRequestHeaders().getFirst("Authorization"));
                byte[] response = """
                    {"choices":[{"message":{"content":"厨房"}}]}
                    """.getBytes(StandardCharsets.UTF_8);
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
        assertNotEquals("test-secret",db.queryForObject("SELECT api_key FROM user_configs",String.class));
        call("POST","auth/logout","{}",204);
        call("GET","auth/me","",401);
        call("POST","auth/login",first.replace("test-pass","wrong-password"),401);
        call("POST","auth/register",first.replace("alice","bob"),201);
        assertFalse(call("GET","assistant/settings","",200).get("hasKey").asBoolean());
        call("POST","auth/login",first,200);
        assertEquals(2048,call("GET","assistant/settings","",200).get("context").asInt());
        call("PUT","assistant/settings",config.replace("test-secret",""),200);
        call("POST","items","{\"name\":\"milk\"}",201);
        assertEquals("厨房",call("POST","assistant/chat",chat,200).get("answer").asString());
        var messages = sent.get().get("messages");
        assertEquals(4,messages.size());
        assertTrue(messages.get(0).get("content").asString().contains("milk"));
        assertEquals("hello",messages.get(1).get("content").asString());
        call("POST","assistant/chat",chat.replace("true","false"),200);
        assertFalse(sent.get().toString().contains("milk"));
        call("PUT","assistant/settings",config.replace("test-secret","invalid"),200);
        call("POST","assistant/chat",chat,502);
        call("PUT","assistant/settings",config.replace("\"key\":\"test-secret\"","\"clearKey\":true"),200);
        call("POST","assistant/chat",chat,422);
        db.update("UPDATE users SET status='DISABLED' WHERE username='alice'");
        call("GET","assistant/settings","",401);
        call("POST","auth/login",first,401);
    }
}
