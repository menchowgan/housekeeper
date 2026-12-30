package com.housekeeper.services;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

class PluginRegistryTest {
    private final ObjectMapper json=new ObjectMapper();
    private final DriverManagerDataSource source=new DriverManagerDataSource(
            "jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DB_CLOSE_DELAY=-1");
    private final JdbcTemplate db=new JdbcTemplate(source);
    private final DataSourceTransactionManager manager=new DataSourceTransactionManager(source);
    private final TransactionTemplate tx=new TransactionTemplate(manager);
    private final List<String> calls=new ArrayList<>();
    private final SpacePlugin plugin=new SpacePlugin(db) {
        public void onEnable(long owner,State s) { calls.add("enable"); }
        public void onDisable(long owner,State s) { calls.add("disable"); }
        public void onConfigure(long owner,State old,State next) {
            calls.add("configure");
            if(next.options().get("expiryDays")==99) throw new IllegalStateException("test rollback");
        }
    };
    private final PluginRegistry registry=new PluginRegistry(List.of(plugin),db,manager,json);
    private final ToolRegistry tools=new ToolRegistry(List.of(plugin),registry,null,json);
    @BeforeEach void setup() {
        var init=new ResourceDatabasePopulator(new ClassPathResource("schema.sql"));
        init.execute(source);
        db.update("INSERT INTO users(id,username,password_hash,role) VALUES(1,'one','disabled','MEMBER'),(2,'two','disabled','ADMIN')");
        db.update("INSERT INTO plugin_settings(owner_id,plugin_id,enabled,topics) VALUES(2,'space',TRUE,'')");
        init.execute(source);
    }

    private void save(boolean enabled,Set<ServerPlugin.Permission> grants,int days,long revision) {
        tx.executeWithoutResult(x->registry.configure(1,"space",enabled,Set.of(),grants,
                Map.of("expiryDays",json.valueToTree(days)),revision));
    }

    @Test void grantsLifecycleAndRollback() {
        assertEquals(3,tools.definitions(2,true).size());
        assertEquals(2,tools.definitions(1,true).size());
        assertThrows(ResponseStatusException.class,()->save(true,Set.of(),7,0));
        assertThrows(ResponseStatusException.class,()->save(true,Set.of(ServerPlugin.Permission.EVENT_COUNTS),7,0));
        assertThrows(ResponseStatusException.class,()->save(true,plugin.permissions(),366,0));
        save(true,plugin.permissions(),14,0);
        var allowed=tools.definitions(1,true);
        assertEquals(3,allowed.size());
        assertTrue(tools.definitions(1,false).isEmpty());
        save(true,plugin.permissions(),14,1);
        assertEquals(List.of("configure","enable"),calls);
        assertEquals(409,assertThrows(ResponseStatusException.class,()->save(false,Set.of(),7,0)).getStatusCode().value());
        assertThrows(IllegalStateException.class,()->save(true,plugin.permissions(),99,1));
        assertEquals(14,registry.load(1).get("space").options().get("expiryDays"));
        assertEquals(7,registry.load(2).get("space").options().get("expiryDays"));
        db.update("INSERT INTO items(owner_id,name,expires_on) VALUES(1,'sample',?)",
                java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).plusDays(12));
        String args="{\"query\":\"expiring\"}";
        assertEquals(1,tools.execute(1,null,allowed,"space",args,new HashMap<>()).locations().size());
        save(false,Set.of(),14,1);
        assertEquals(List.of("configure","disable"),calls.subList(calls.size()-2,calls.size()));
        assertThrows(AssistantService.ProviderFailure.class,()->tools.execute(1,null,allowed,"space",args,new HashMap<>()));
        assertThrows(AssistantService.ProviderFailure.class,()->tools.execute(2,null,List.of(),"space",args,new HashMap<>()));
        assertEquals(3,tools.definitions(2,true).size());
        db.update("UPDATE user_roles SET role_id=(SELECT id FROM roles WHERE code='USER') WHERE user_id=2");
        assertEquals(2,tools.definitions(2,true).size());
    }

    @Test void discoversAnotherToolWithoutChatServiceChanges() {
        var extra=new ServerPlugin.Tool() {
            public String id() { return "example"; }
            public String version() { return "1"; }
            public Set<Permission> permissions() { return Set.of(Permission.INVENTORY_READ); }
            public List<Object> definitions() {
                return List.of(InventoryTools.tool("example_read","Example","query","list","keyword"));
            }
            public ToolRegistry.Result execute(String name,String args,ToolRegistry.Context ctx) {
                return new ToolRegistry.Result(ctx.owner());
            }
        };
        var reg=new PluginRegistry(List.of(extra),db,manager,json);
        var registryTools=new ToolRegistry(List.of(extra),reg,null,json);
        tx.executeWithoutResult(x->reg.configure(1,extra.id(),true,Set.of(),extra.permissions(),Map.of(),0L));
        var defs=registryTools.definitions(1,true);
        assertEquals(3,defs.size());
        assertEquals(1L,registryTools.execute(1,null,defs,"example_read","{}",new HashMap<>()).value());
        assertThrows(AssistantService.ProviderFailure.class,
            ()->registryTools.execute(2,null,defs,"example_read","{}",new HashMap<>()));
    }

    @Test void rejectsCollisions() {
        var conflicting=new SpacePlugin(db) {
            public List<Object> definitions() { return InventoryTools.TOOLS; }
        };
        assertThrows(IllegalStateException.class,()->new ToolRegistry(List.of(conflicting),registry,null,json));
    }
}
