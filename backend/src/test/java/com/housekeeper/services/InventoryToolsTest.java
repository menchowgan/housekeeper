package com.housekeeper.services;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Map;
import org.junit.jupiter.api.Test;

class InventoryToolsTest {
    @Test void relativeQuantityRequiresSeenStock() {
        var tools=new InventoryTools(null,null,null);
        var change=new InventoryTools.Change("update",1L,null,null,null,null,null,null,-3,null);
        assertThrows(AssistantService.ProviderFailure.class,()->tools.propose(change,Map.of()));
        assertEquals(5,tools.propose(change,stock(8)).change().quantity());
        assertEquals("delete",tools.propose(change,stock(3)).change().action());
        assertThrows(InventoryTools.InvalidQuantity.class,()->tools.propose(change,stock(2)));
    }

    private Map<Long,InventoryTools.Row> stock(int quantity) {
        return Map.of(1L,new InventoryTools.Row(1L,"草莓",quantity,1L,"厨房",2L,"冰箱",null,null,1));
    }
}
