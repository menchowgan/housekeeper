package com.housekeeper.services;

import static org.junit.jupiter.api.Assertions.*;
import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.*;

@EnabledIfSystemProperty(named="housekeeper.benchmark",matches="true")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
        "HK_VECTOR_URL=","spring.datasource.url=jdbc:h2:mem:perf;MODE=MySQL;DB_CLOSE_DELAY=-1;QUERY_STATISTICS=TRUE;QUERY_STATISTICS_MAX_ENTRIES=4096",
        "spring.sql.init.mode=always"})
class PerformanceTest {
    @Value("${local.server.port}") int port;
    @Autowired InventoryTools tools;
    @Autowired PerformanceMonitor monitor;
    @Autowired UserService users;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    private final HttpClient client=HttpClient.newBuilder()
            .cookieHandler(new java.net.CookieManager(null,java.net.CookiePolicy.ACCEPT_ALL)).build();

    private JsonNode send(String path,Object data) throws Exception {
        var req=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/"+path))
                .header("Content-Type","application/json")
                .method(path.contains("sessions/")?"PUT":"POST",HttpRequest.BodyPublishers.ofString(json.writeValueAsString(data))).build();
        var r=client.send(req,HttpResponse.BodyHandlers.ofString());
        assertTrue(r.statusCode()/100==2,r.body());
        return json.readTree(r.body());
    }

    private JsonNode getStock(String endpoint) throws Exception {
        var get=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/items/"+endpoint)).GET().build();
        var response=client.send(get,HttpResponse.BodyHandlers.ofString());
        assertEquals(200,response.statusCode());
        return json.readTree(response.body());
    }

    long statements() {
        return db.queryForObject("""
            SELECT COALESCE(SUM(EXECUTION_COUNT),0) FROM INFORMATION_SCHEMA.QUERY_STATISTICS
            WHERE LOWER(SQL_STATEMENT) NOT LIKE '%query_statistics%' AND (LOWER(SQL_STATEMENT) LIKE '%into items%'
              OR LOWER(SQL_STATEMENT) LIKE '%from items i%'
              OR LOWER(SQL_STATEMENT) LIKE '%room_items%'
              OR LOWER(SQL_STATEMENT) LIKE '%from rooms%')
            """,Long.class);
    }

    long settingsQueries() {
        return db.queryForObject("""
            SELECT COALESCE(SUM(EXECUTION_COUNT),0) FROM INFORMATION_SCHEMA.QUERY_STATISTICS
            WHERE LOWER(SQL_STATEMENT) NOT LIKE '%query_statistics%'
              AND LOWER(SQL_STATEMENT) LIKE '%from plugin_settings%'
            """,Long.class);
    }

    private long planReads() {
        return db.queryForObject("""
            SELECT COALESCE(SUM(EXECUTION_COUNT),0) FROM INFORMATION_SCHEMA.QUERY_STATISTICS
            WHERE LOWER(SQL_STATEMENT) NOT LIKE '%query_statistics%' AND
              (LOWER(SQL_STATEMENT) LIKE '%from floor_plans%' OR LOWER(SQL_STATEMENT) LIKE '%from floor_plan_elements%')
            """,Long.class);
    }

    @Test void exportUsesTwoPlanQueries() throws Exception {
        long owner=send("auth/register",Map.of("username","planperf","password","Example-test1")).path("id").asLong();
        db.update("INSERT INTO floor_plans(owner_id,name) SELECT ?,CONCAT('Plan ',X) FROM SYSTEM_RANGE(1,20)",owner);
        var get=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/floor-plans/export")).GET().build();
        assertEquals(200,client.send(get,HttpResponse.BodyHandlers.ofString()).statusCode());
        long before=planReads();
        var response=client.send(get,HttpResponse.BodyHandlers.ofString());
        assertEquals(20,json.readTree(response.body()).path("plans").size());
        long queries=planReads()-before;
        assertEquals(2,queries);
        System.out.println("BENCH exportPlans=20 planSQL="+queries);
    }

    @Test void measure() throws Exception {
        long owner=send("auth/register",Map.of("username","perf","password","Example-test1")).path("id").asLong();
        long room=send("rooms",Map.of("name","Kitchen")).path("id").asLong();
        db.update("INSERT INTO items(owner_id,name,quantity) SELECT ?,CONCAT('Item ',X),1 FROM SYSTEM_RANGE(1,5000)",owner);
        long baseline=statements();
        var overview=getStock("overview");
        assertEquals(5000,overview.path("records").asInt());
        assertEquals(4,overview.path("recent").size());
        long overviewSql=statements()-baseline;
        assertEquals(3,overviewSql);
        baseline=statements();
        var lastPage=getStock("page?page=167&size=30");
        assertEquals(20,lastPage.path("rows").size());
        assertEquals(2,statements()-baseline);
        System.out.printf("BENCH inventory=5000 overviewSQL=%d pageSQL=2 overviewBytes=%d%n",
                overviewSql,json.writeValueAsString(overview).getBytes(StandardCharsets.UTF_8).length);
        var query=new InventoryTools.Query("search","Item 4999",null,null,null,null,null);
        long[] samples=new long[25];
        for(int i=-5;i<samples.length;i++){
            var seen=new HashMap<Long,InventoryTools.Row>();
            long start=System.nanoTime();
            tools.read(owner,query,seen);
            if(i>=0) samples[i]=System.nanoTime()-start;
            assertEquals(1,seen.size());
        }
        var seen=new HashMap<Long,InventoryTools.Row>();
        var page=json.valueToTree(tools.read(owner,new InventoryTools.Query("search","item",null,null,null,null,4997),seen));
        assertEquals(5000,page.path("matches").asInt());
        assertEquals(3,seen.size());
        assertTrue(json.valueToTree(tools.read(owner,new InventoryTools.Query("search","%",null,null,null,null,0),seen))
                .path("results").isEmpty());
        var batch=Map.of("items",Collections.nCopies(30,Map.of("roomId",room,"name","Egg","quantity",3)));
        send("items/batch",batch);
        long configs=settingsQueries();
        long before=statements();
        assertEquals(30,send("items/batch",batch).size());
        long sql=statements()-before;
        assertEquals(configs,settingsQueries());
        users.assignRole(0,owner,"MEMBER");
        String path="assistant/sessions/"+send("assistant/sessions",Map.of("provider","custom")).path("id").asString();
        var turn=Map.of("question","hello","answer","x".repeat(1024),"inventory",false);
        send(path,Map.of("revision",0,"turns",Collections.nCopies(100,turn)));
        Map<String,Object> body=Map.of("revision",1,"from",100,"turns",List.of(turn),"extract",false);
        send(path,body);
        assertTrue(json.writeValueAsString(body).length()<1500);
        var stats=json.valueToTree(tools.read(owner,new InventoryTools.Query("stats","Egg","kitchen",null,null,null,null),seen));
        assertEquals(180,stats.path("quantity").asInt());
        assertTrue(sql > 0 && sql <= 4,"Inventory SQL count: "+sql);
        assertEquals(101,db.queryForObject("SELECT COUNT(*) FROM assistant_turns",Integer.class));
        monitor.sample();
        var performance=monitor.current();
        assertTrue(performance.requests()>0);
        assertTrue(performance.slowest().stream().allMatch(row->row.route().contains("/api/")));
        assertFalse(performance.slowest().toString().contains(path));
        Arrays.sort(samples);
        System.out.printf(Locale.ROOT,"BENCH searchMedianMs=%.3f searchP95Ms=%.3f batchSQL=%d appendBytes=%d%n",
                samples[12]/1e6,samples[23]/1e6,sql,json.writeValueAsString(body).getBytes(StandardCharsets.UTF_8).length);
    }
}
