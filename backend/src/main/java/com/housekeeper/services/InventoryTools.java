package com.housekeeper.services;

import com.housekeeper.mappers.*;
import com.housekeeper.dto.StockEntry;
import com.housekeeper.model.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class InventoryTools {
    private final ItemMapper items;
    private final RoomMapper rooms;
    private final FloorPlanService plans;

    public InventoryTools(ItemMapper items, RoomMapper rooms, FloorPlanService plans) {
        this.items = items;
        this.rooms = rooms;
        this.plans = plans;
    }

    private static Object tool(String name, String description, String key, String actions, String fields) {
        Map<String,Object> properties = new LinkedHashMap<>();
        properties.put(key, Map.of("type","string","enum",actions.split(" ")));
        for (String field : fields.split(" ")) {
            String[] parts = field.split(":");
            properties.put(parts[0], Map.of("type",parts.length == 2 ? "integer" : "string"));
        }
        if ("propose".equals(name)) {
            var entry = new LinkedHashMap<>(properties);
            entry.keySet().removeAll(List.of("action","id","delta","remindAt"));
            properties.put("items",Map.of("type","array","minItems",1,"maxItems",30,
                    "items",Map.of("type","object","properties",entry,
                                   "required",List.of("name","quantity","roomId"))));
        }
        return Map.of("type","function","function", Map.of("name",name,"description",description,
                "parameters",Map.of("type","object","properties",properties,"required",List.of(key))));
    }

    static final List<Object> TOOLS = List.of(
        tool("inventory","Read matching stock only. Use exact item id for detail. Expiring includes overdue, default 7 days. Offset pages of 10.",
             "query","search detail expiring rooms furniture stats","keyword room furniture id:i days:i offset:i"),
        tool("propose","Only on explicit request. For multiple additions use one action=add with items array only. For add look up room first; for stock changes search first. update: delta is signed relative change, quantity is absolute; expiresOn YYYY-MM-DD. remind: name is reminder text; optional remindAt YYYY-MM-DDTHH:mm (Shanghai). Omit unchanged fields.",
             "action","add update move delete remind","id:i name quantity:i expiresOn roomId:i furnitureId:i delta:i remindAt")
    );

    record Query(String query, String keyword, String room, String furniture, Long id, Integer days, Integer offset) {}
    record Change(String action, Long id, String name, Integer quantity, LocalDate expiresOn, Long roomId, Long furnitureId, List<StockEntry> items, Integer delta, LocalDateTime remindAt) {}
    record Row(long id, String name, int quantity, Long roomId, String room, Long furnitureId,
               String furniture, LocalDate expiresOn, Long daysRemaining) {}
    record Proposal(Change change, Row before) {}

    private boolean matches(String value, String filter) {
        return filter == null || filter.isBlank() || value != null &&
                value.toLowerCase(Locale.ROOT).contains(filter.strip().toLowerCase(Locale.ROOT));
    }

    private Object page(List<?> list, int offset) {
        return Map.of("matches",list.size(),"results",list.stream().skip(offset).limit(10).toList());
    }

    Object read(long owner, Query q, Map<Long,Row> seen) {
        int offset = Math.max(0, Objects.requireNonNullElse(q.offset(),0));
        Map<Long,String> names = new LinkedHashMap<>();
        rooms.rooms(owner).forEach(r -> names.put(r.id(),r.name()));
        if ("rooms".equals(q.query()))
            return page(names.entrySet().stream().filter(e -> matches(e.getValue(),q.keyword()))
                    .map(e -> Map.of("id",e.getKey(),"name",e.getValue())).toList(),offset);
        if ("furniture".equals(q.query()))
            return page(plans.furniture().stream().filter(f -> matches(f.name(),q.keyword())
                    && matches(names.get(f.roomId()),q.room())).toList(),offset);
        if (!Set.of("search","detail","expiring","stats").contains(q.query())
                || "detail".equals(q.query()) && q.id()==null) throw new AssistantService.ProviderFailure();
        var rows = items.items(owner,null,null).stream()
            .filter(i -> (q.id()==null || i.id()==q.id()) && matches(i.name(),q.keyword())
                    && matches(names.get(i.roomId()),q.room()) && matches(i.furnitureName(),q.furniture()))
            .filter(i -> !"expiring".equals(q.query()) || i.getRemainingDays()!=null
                    && i.getRemainingDays() <= Objects.requireNonNullElse(q.days(),7))
            .map(i -> new Row(i.id(),i.name(),i.quantity(),i.roomId(),names.get(i.roomId()),
                    i.furnitureId(),i.furnitureName(),i.expiresOn(),i.getRemainingDays())).toList();
        if ("stats".equals(q.query()))
            return Map.of("records",rows.size(),"quantity",rows.stream().mapToLong(Row::quantity).sum());
        rows.stream().skip(offset).limit(10).forEach(r -> seen.put(r.id(),r));
        return page(rows,offset);
    }

    static class InvalidQuantity extends RuntimeException {
        final int available;
        InvalidQuantity(int available) { this.available=available; }
    }

    Proposal propose(Change c, Map<Long,Row> seen) {
        if ("remind".equals(c.action())) {
            if (c.name()==null || c.name().isBlank() || c.name().length()>300 || c.id()!=null
                    || c.quantity()!=null || c.delta()!=null || c.expiresOn()!=null || c.roomId()!=null
                    || c.furnitureId()!=null || c.items()!=null) throw new AssistantService.ProviderFailure();
            return new Proposal(c,null);
        }
        if (c.remindAt()!=null) throw new AssistantService.ProviderFailure();
        if (c.delta()!=null) {
            var row=seen.get(c.id());
            if (!"update".equals(c.action()) || row==null || c.quantity()!=null || c.delta()==0
                    || c.items()!=null || c.name()!=null || c.roomId()!=null || c.furnitureId()!=null)
                throw new AssistantService.ProviderFailure();
            long quantity=(long)row.quantity()+c.delta();
            if (quantity<0 || quantity>Integer.MAX_VALUE) throw new InvalidQuantity(row.quantity());
            return new Proposal(new Change(quantity==0?"delete":"update",row.id(),null,(int)quantity,
                    c.expiresOn(),null,null,null,c.delta(),null),row);
        }
        boolean add = "add".equals(c.action());
        if (c.items()!=null) {
            if (!add || c.id()!=null || c.name()!=null || c.quantity()!=null || c.roomId()!=null
                    || c.furnitureId()!=null || c.expiresOn()!=null || c.items().isEmpty() || c.items().size()>30)
                throw new AssistantService.ProviderFailure();
            for (var entry : c.items()) {
                if (entry==null || entry.name()==null || entry.name().isBlank() || entry.name().length()>100)
                    throw new AssistantService.ProviderFailure();
            }
            return new Proposal(c,null);
        }
        if (c.action()==null || !Set.of("add","update","move","delete").contains(c.action())
                || (add ? c.name()==null || c.id()!=null : !seen.containsKey(c.id()))
                || c.name()!=null && (c.name().isBlank() || c.name().length()>100)
                || c.quantity()!=null && c.quantity()<1
                || "move".equals(c.action()) && c.roomId()==null && c.furnitureId()==null)
            throw new AssistantService.ProviderFailure();
        return new Proposal(c,seen.get(c.id()));
    }
}
