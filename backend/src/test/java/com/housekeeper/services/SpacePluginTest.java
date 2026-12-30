package com.housekeeper.services;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;

class SpacePluginTest {
    @Test void filtersAndBoundaries() {
        var source=new DriverManagerDataSource("jdbc:h2:mem:spacetools;MODE=MySQL;DB_CLOSE_DELAY=-1");
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(source);
        var db=new JdbcTemplate(source);
        var plugin=new SpacePlugin(db);
        db.update("INSERT INTO floor_plans(id,owner_id,name) VALUES(1,1,'Home'),(2,2,'Other')");
        db.update("INSERT INTO rooms(id,owner_id,name) VALUES(1,1,'厨房')");
        db.update("""
            INSERT INTO floor_plan_elements(id,floor_plan_id,element_type,x,y,width,height,fill_color,border_color,z_index,label)
            VALUES(1,1,'FURNITURE',0,0,90,90,'#eeeeee','#ffffff',1,'冰箱'),
                  (2,2,'FURNITURE',0,0,90,90,'#eeeeee','#ffffff',1,'冰箱')
            """);
        db.update("INSERT INTO items(id,owner_id,name,expires_on) VALUES(1,1,'牛奶%_','2020-01-01'),(2,2,'牛奶%_',NULL)");
        db.update("INSERT INTO furniture_items VALUES(1,1),(2,2)");
        db.update("INSERT INTO room_items(item_id,room_id) VALUES(1,1)");
        var page=plugin.read(1,new InventoryTools.Query("contents"," %_ ","厨房","冰箱",null,null,null));
        assertEquals(1,page.results().size());
        assertTrue(plugin.read(1,new InventoryTools.Query("contents",null,null,"冰箱",2L,null,null)).results().isEmpty());
        assertEquals(1L,plugin.read(1,new InventoryTools.Query("distribution",null,null,null,null,null,null))
                .results().getFirst().quantity());
        assertEquals(1L,page.results().getFirst().planId());
        assertEquals(1L,page.results().getFirst().furnitureId());
        var locate=new InventoryTools.Query("locate",null,null,null,null,null,null);
        var shelf=new com.housekeeper.dto.ChatInput.Scope("furniture",1);
        var other=new com.housekeeper.dto.ChatInput.Scope("furniture",2);
        assertEquals(1,plugin.read(1,locate,shelf).results().size());
        assertTrue(plugin.read(1,locate,other).results().isEmpty());
        db.update("INSERT INTO users(id,username,password_hash) VALUES(1,'scope_fixture','disabled')");
        db.update("INSERT INTO plugin_settings(owner_id,plugin_id,enabled,topics) VALUES(1,'space',TRUE,'')");
        assertEquals("冰箱",plugin.resolve(1,shelf));
        assertNull(plugin.resolve(1,other));
        assertEquals(1,plugin.read(1,new InventoryTools.Query("layout",null,null,null,null,null,null)).results().size());
        assertEquals(1,plugin.read(1,new InventoryTools.Query("expiring",null,null,null,null,7,null)).results().size());
        assertTrue(plugin.read(3,new InventoryTools.Query("locate",null,null,null,null,null,null)).results().isEmpty());
        db.update("INSERT INTO items(id,owner_id,name) SELECT X,1,'sample' FROM SYSTEM_RANGE(3,13)");
        var first=plugin.read(1,new InventoryTools.Query("locate",null,null,null,null,null,0));
        assertTrue(first.hasMore());
        assertEquals(10,first.results().size());
        assertNull(first.results().getFirst().planId());
        assertEquals(2,plugin.read(1,new InventoryTools.Query("locate",null,null,null,null,null,10)).results().size());
        assertThrows(IllegalArgumentException.class,()->plugin.read(1,new InventoryTools.Query("move",null,null,null,null,null,null)));
    }
}
