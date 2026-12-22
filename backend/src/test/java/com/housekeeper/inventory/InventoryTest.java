package com.housekeeper.inventory;

import static org.junit.jupiter.api.Assertions.*;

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
    "spring.datasource.url=jdbc:h2:mem:inventory;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.sql.init.mode=always"
})
class InventoryTest {
    @Value("${local.server.port}") int port;
    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    private JsonNode request(String method, String path, String body, int status) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/" + path))
            .header("Accept", "application/json").header("Content-Type", "application/json");
        var response = client.send(builder.method(method, HttpRequest.BodyPublishers.ofString(body)).build(),
            HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), method + " " + path + " " + response.body());
        return json.readTree(response.body());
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
        request("PUT", path, "{\"name\":\"牛奶\",\"roomId\":" + room + "}", 200);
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
            request("PUT", path, "{\"name\":\"错误\",\"roomId\":9999}", 404);
            assertEquals("苹果", request("GET", path, "", 200).get("name").asString());
            request("DELETE", path, "", 204);
            request("GET", path + "/room", "", 404);
        }
        request("DELETE", "rooms/" + room, "", 204);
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
             "elements":[{"elementType":"ROOM","roomId":%d,"x":0,"y":0,"width":160,"height":140,
             "fillColor":"#abcdef","borderColor":"#345678","points":"0,0 1000,0 0,1000"}]}
            """.formatted(room);
        request("PUT", path+"/layout", layout.replace("160","1400"), 400);
        request("PUT", path+"/layout", layout, 200);
        request("PUT", path+"/layout", layout, 409);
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
}
