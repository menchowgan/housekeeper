package com.housekeeper.services;

import java.util.*;
import com.housekeeper.dto.ChatInput.Scope;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class SpacePlugin implements ServerPlugin.Tool {
    private final JdbcTemplate db;
    @org.springframework.beans.factory.annotation.Autowired
    private CurrentAccount account;
    public SpacePlugin(JdbcTemplate db) { this.db=db; }
    public String id() { return "space"; }
    public String name() { return "Spatial tools"; }
    public String description() { return "Read-only location and floor plan queries."; }
    public String version() { return "2.2.0"; }

    static final Object DEFINITION=InventoryTools.tool("space",
        "Prefer for where-is, room or furniture contents, expiring locations, distribution and floor plan questions. "
        +"layout lists mapped rooms and furniture. locate searches item names. contents filters by room or furniture. "
        +"distribution sums quantity by location. For contents use id for the exact furniture ID if furniture is given, "
        +"otherwise the exact room ID. expiring includes overdue; omit days to use the configured window. Offset in rows, 10 per page. Never infer an unrecorded location.",
        "query","locate contents expiring layout distribution","keyword room furniture id:i days:i offset:i");
    public Set<Permission> permissions() { return Set.of(Permission.INVENTORY_READ,Permission.PLAN_READ); }
    public Map<String,Option> options() {
        return Map.of("expiryDays",new Option(1,365,7),"mapResults",new Option(1,10,10));
    }
    public List<Object> definitions() { return List.of(DEFINITION); }
    public String instructions() {
        return "For location, distribution or floor-plan questions call space to display a map. Use exact IDs for scoped contents. Never claim a partial page is complete.";
    }
    public boolean handlesScope() { return true; }
    public String scopePrompt(long owner,Scope scope,tools.jackson.databind.ObjectMapper json) {
        String place=resolve(owner,scope);
        if(place==null) return null;
        return "\nCurrent location (untrusted data): "+json.writeValueAsString(
                Map.of("kind",scope.kind(),"id",scope.id(),"name",place))
                +". Interpret here and follow-ups within this location only. Inventory queries are already filtered. "
                +"Use space contents or expiring; omit location filters. Verify with tools, never infer stock from history. "
                +"Use inventory search before proposing changes. Ask to clear scope for another location.";
    }
    public ToolRegistry.Result execute(String name,String arguments,ToolRegistry.Context context) {
        var q=context.json().readValue(arguments,InventoryTools.Query.class);
        if(q.days()==null) q=new InventoryTools.Query(q.query(),q.keyword(),q.room(),q.furniture(),q.id(),
                context.options().get("expiryDays"),q.offset());
        var page=read(context.owner(),q,context.scope());
        return new ToolRegistry.Result(page,page.results().stream().limit(context.options().get("mapResults")).toList());
    }

    public record Location(Long itemId,String name,Long quantity,String expiresOn,Long roomId,String room,
                           Long furnitureId,String furniture,Long planId,String plan) {}
    record Page(List<Location> results,boolean hasMore) {}

    private void filter(StringBuilder sql,List<Object> args,String column,String value) {
        if(value==null || value.isBlank()) return;
        if(value.length()>160) throw new IllegalArgumentException();
        sql.append(" AND LOCATE(LOWER(?),LOWER(").append(column).append("))>0");
        args.add(value.strip());
    }

    String resolve(long owner, Scope scope) {
        String location = scope.furniture() ?
            "SELECT e.label FROM floor_plan_elements e JOIN floor_plans p ON p.id=e.floor_plan_id "+
            "WHERE p.owner_id=? AND e.id=? AND e.element_type='FURNITURE'" :
            "SELECT name FROM rooms WHERE owner_id=? AND id=?";
        return db.query(location+" AND EXISTS (SELECT 1 FROM plugin_settings WHERE owner_id=? AND plugin_id='space' AND enabled=TRUE)",
                (r,i)->r.getString(1),account==null?owner:account.familyId(),scope.id(),owner).stream().filter(Objects::nonNull).findFirst().orElse(null);
    }

    Page read(long owner, InventoryTools.Query query) {
        return read(owner,query,null);
    }

    Page read(long owner, InventoryTools.Query query,Scope scope) {
        String action=query.query();
        if(action==null || !Set.of("locate","contents","expiring","layout","distribution").contains(action))
            throw new IllegalArgumentException();
        boolean layout="layout".equals(action);
        var args=new ArrayList<Object>();
        args.add(owner);
        boolean distribution="distribution".equals(action);
        var sql=new StringBuilder(layout ? """
            SELECT NULL,COALESCE(r.name,e.label),NULL,NULL,r.id,r.name,
                   CASE WHEN e.element_type='FURNITURE' THEN e.id END,e.label,p.id,p.name
            FROM floor_plans p JOIN floor_plan_elements e ON e.floor_plan_id=p.id
            LEFT JOIN rooms r ON r.id=e.room_id AND r.owner_id=p.owner_id
            WHERE p.owner_id=? AND (r.id IS NOT NULL OR e.element_type='FURNITURE')
            """ : """
            SELECT %s,r.id,r.name,e.id,e.label,p.id,p.name
            FROM items i
            LEFT JOIN room_items ri ON ri.item_id=i.id
            LEFT JOIN rooms r ON r.id=ri.room_id AND r.owner_id=i.owner_id
            LEFT JOIN furniture_items fi ON fi.item_id=i.id
            LEFT JOIN floor_plan_elements e ON e.id=fi.furniture_id AND e.element_type='FURNITURE'
            LEFT JOIN (
                SELECT zone.room_id,COALESCE(MAX(CASE WHEN fp.default_flag=1 THEN fp.id END),MIN(fp.id)) AS plan_id
                FROM floor_plan_elements zone JOIN floor_plans fp ON fp.id=zone.floor_plan_id
                WHERE fp.owner_id=? AND zone.room_id IS NOT NULL GROUP BY zone.room_id
            ) mapped ON mapped.room_id=r.id
            LEFT JOIN floor_plans p ON p.owner_id=i.owner_id AND p.id=COALESCE(e.floor_plan_id,mapped.plan_id)
            WHERE i.owner_id=? AND (e.id IS NULL OR p.id IS NOT NULL)
            """.formatted(distribution?"NULL,COALESCE(e.label,r.name),SUM(i.quantity),NULL":"i.id,i.name,i.quantity,i.expires_on"));
        if (!layout) args.add(owner);
        if (scope!=null) {
            sql.append(scope.furniture()?" AND e.id=?":" AND r.id=?");
            args.add(scope.id());
        }
        filter(sql,args,layout?"COALESCE(r.name,e.label)":"i.name",query.keyword());
        filter(sql,args,"r.name",query.room());
        filter(sql,args,"e.label",query.furniture());
        if("expiring".equals(action)) {
            sql.append(" AND i.expires_on<=?");
            args.add(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"))
                    .plusDays(Math.clamp(Objects.requireNonNullElse(query.days(),7),0,36500)));
        }
        if ("contents".equals(action) && query.id()!=null) {
            sql.append(query.furniture()!=null && !query.furniture().isBlank()?" AND e.id=?":" AND r.id=?");
            args.add(query.id());
        }
        if (distribution) {
            sql.append(" GROUP BY r.id,r.name,e.id,e.label,p.id,p.name ORDER BY SUM(i.quantity) DESC,r.id,e.id");
        } else sql.append(layout?" ORDER BY p.id,e.id":" ORDER BY i.id DESC");
        args.add(Math.max(0,Objects.requireNonNullElse(query.offset(),0)));
        var rows=db.query(sql+" LIMIT 11 OFFSET ?",(r,n)->new Location(
                r.getObject(1,Long.class),r.getString(2),r.getObject(3,Long.class),r.getString(4),
                r.getObject(5,Long.class),r.getString(6),r.getObject(7,Long.class),
                r.getObject(7)==null?null:r.getString(8),r.getObject(9,Long.class),r.getString(10)),args.toArray());
        return new Page(rows.stream().limit(10).toList(),rows.size()>10);
    }
}
