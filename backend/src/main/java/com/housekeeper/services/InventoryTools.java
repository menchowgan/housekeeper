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
    private final org.springframework.jdbc.core.JdbcTemplate db;
    private final RoomMapper rooms;
    private final FloorPlanService plans;

    public InventoryTools(org.springframework.jdbc.core.JdbcTemplate db, RoomMapper rooms, FloorPlanService plans) {
        this.db = db;
        this.rooms = rooms;
        this.plans = plans;
    }

    static Object tool(String name, String description, String key, String actions, String fields) {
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

    static final Object SEARCH = tool("inventory","Read matching stock only. Use exact item id for detail. Expiring includes overdue, default 7 days. Offset pages of 10.",
             "query","search detail expiring rooms furniture stats","keyword room furniture id:i days:i offset:i");
    static final Object PROPOSE = tool("propose","Only on explicit request. For multiple additions use one action=add with items array only. For add look up room first; for stock changes search first. update: delta is signed relative change, quantity is absolute; expiresOn YYYY-MM-DD. remind: name is reminder text; optional remindAt YYYY-MM-DDTHH:mm (Shanghai). Omit unchanged fields.",
             "action","add update move delete remind","id:i name quantity:i expiresOn roomId:i furnitureId:i delta:i remindAt");
    static final List<Object> TOOLS=List.of(SEARCH,PROPOSE);

    record Query(String query, String keyword, String room, String furniture, Long id, Integer days, Integer offset) {}
    record Change(String action, Long id, String name, Integer quantity, LocalDate expiresOn, Long roomId, Long furnitureId, List<StockEntry> items, Integer delta, LocalDateTime remindAt) {}
    record Row(long id, String name, int quantity, Long roomId, String room, Long furnitureId,
               String furniture, LocalDate expiresOn, Long daysRemaining,long version) {}
    record Proposal(Change change, Row before, String operationId) {
        Proposal(Change change,Row before) { this(change,before,java.util.UUID.randomUUID().toString()); }
    }

    private boolean matches(String value, String filter) {
        return filter == null || filter.isBlank() || value != null &&
                value.toLowerCase(Locale.ROOT).contains(filter.strip().toLowerCase(Locale.ROOT));
    }

    private void filter(StringBuilder sql,List<Object> args,String column,String text) {
        if (text==null || text.isBlank()) return;
        // LOCATE treats percent and underscore as literal characters.
        sql.append(" AND LOCATE(LOWER(?),LOWER(").append(column).append("))>0");
        args.add(text.strip());
    }

    private Object page(String select,StringBuilder from,List<Object> args,int offset,
                        org.springframework.jdbc.core.RowMapper<?> mapper) {
        var params=new ArrayList<>(args);
        params.add(offset);
        var rows=db.query(select+from+" ORDER BY i.id DESC LIMIT 10 OFFSET ?",mapper,params.toArray());
        long count=rows.size()<10 && (offset==0 || !rows.isEmpty()) ? (long)offset+rows.size()
                : db.queryForObject("SELECT COUNT(*)"+from,Long.class,args.toArray());
        return Map.of("matches",count,"results",rows);
    }

    Object read(long owner, Query q, Map<Long,Row> seen) {
        return read(owner,q,seen,null);
    }

    Object read(long owner, Query q, Map<Long,Row> seen, com.housekeeper.dto.ChatInput.Scope scope) {
        int offset=Math.max(0,Objects.requireNonNullElse(q.offset(),0));
        var args=new ArrayList<Object>();
        args.add(owner);
        if ("rooms".equals(q.query())) {
            var from=new StringBuilder(" FROM rooms i WHERE i.owner_id=?");
            if (scope!=null) {
                if (scope.furniture()) return Map.of("matches",0,"results",List.of());
                from.append(" AND i.id=?");
                args.add(scope.id());
            }
            filter(from,args,"i.name",q.keyword());
            return page("SELECT i.id,i.name",from,args,offset,
                    (r,n)->Map.of("id",r.getLong(1),"name",r.getString(2)));
        }
        if ("furniture".equals(q.query())) {
            Map<Long,String> names=new HashMap<>();
            if(q.room()!=null && !q.room().isBlank())
                rooms.rooms(owner).forEach(r->names.put(r.id(),r.name()));
            // Furniture containment depends on polygon geometry, not just its label.
            var list=plans.furniture().stream()
                    .filter(f->scope==null || (scope.furniture()?scope.id()==f.id():Objects.equals(scope.id(),f.roomId())))
                    .filter(f->matches(f.name(),q.keyword())
                    && matches(names.get(f.roomId()),q.room())).toList();
            return Map.of("matches",list.size(),"results",list.stream().skip(offset).limit(10).toList());
        }
        if (q.query()==null || !Set.of("search","detail","expiring","stats").contains(q.query())
                || "detail".equals(q.query()) && q.id()==null) throw new AssistantService.ProviderFailure();
        LocalDate today=LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        var from=new StringBuilder(" FROM items i LEFT JOIN room_items ri ON ri.item_id=i.id "+"""
                 LEFT JOIN rooms r ON r.id=ri.room_id AND r.owner_id=i.owner_id
                 LEFT JOIN furniture_items fi ON fi.item_id=i.id
                 LEFT JOIN floor_plan_elements e ON e.id=fi.furniture_id
                 WHERE i.owner_id=?
                """);
        if (scope!=null) {
            from.append(scope.furniture()?" AND e.id=?":" AND r.id=?");
            args.add(scope.id());
        }
        if (q.id()!=null) {
            from.append(" AND i.id=?");
            args.add(q.id());
        }
        filter(from,args,"i.name",q.keyword());
        filter(from,args,"r.name",q.room());
        filter(from,args,"e.label",q.furniture());
        if ("expiring".equals(q.query())) {
            long days=Objects.requireNonNullElse(q.days(),7);
            from.append(" AND i.expires_on<=?");
            args.add(today.plusDays(Math.clamp(days,
                    LocalDate.of(1000,1,1).toEpochDay()-today.toEpochDay(),
                    LocalDate.of(9999,12,31).toEpochDay()-today.toEpochDay())));
        }
        if ("stats".equals(q.query()))
            return db.queryForObject("SELECT COUNT(*),COALESCE(SUM(i.quantity),0)"+from,
                    (rs,n)->Map.of("records",rs.getLong(1),"quantity",rs.getLong(2)),args.toArray());
        return page("SELECT i.id,i.name,i.quantity,r.id,r.name,fi.furniture_id,e.label,i.expires_on,i.version",
                from,args,offset,(rs,n)->{
            LocalDate expiry=rs.getObject(8,LocalDate.class);
            var row=new Row(rs.getLong(1),rs.getString(2),rs.getInt(3),rs.getObject(4,Long.class),
                    rs.getString(5),rs.getObject(6,Long.class),rs.getString(7),expiry,
                    expiry==null?null:expiry.toEpochDay()-today.toEpochDay(),rs.getLong(9));
            seen.put(row.id(),row);
            return row;
        });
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
