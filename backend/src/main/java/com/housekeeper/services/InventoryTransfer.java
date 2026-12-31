package com.housekeeper.services;

import static com.housekeeper.services.PluginEvent.Kind.*;
import com.housekeeper.dto.ItemInput;
import com.housekeeper.dto.RoomInput;
import com.housekeeper.mappers.*;
import com.housekeeper.model.Furniture;
import com.housekeeper.model.Item;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@Service
public class InventoryTransfer {
    private final PluginEvents events;
    static final String FORMAT="housekeeper.inventory";
    public record Place(String plan,String name) {}
    public record Row(String name,String description,String imageUrl,int quantity,LocalDate expiresOn,
                      String room,Place furniture) {}
    public record Snapshot(String format,int version,List<RoomInput> rooms,List<Row> items) {}
    public record Result(int addedRooms,int reusedRooms,int addedItems,int skippedItems,int unmatchedFurniture) {}

    private final CurrentAccount account;
    private final JdbcTemplate db;
    private final RoomMapper rooms;
    private final ItemMapper items;
    private final FloorPlanService plans;

    public InventoryTransfer(CurrentAccount account,JdbcTemplate db,RoomMapper rooms,ItemMapper items,FloorPlanService plans, PluginEvents events) {
        this.events = events;
        this.account=account;
        this.db=db;
        this.rooms=rooms;
        this.items=items;
        this.plans=plans;
    }

    private static Place place(Furniture f) { return new Place(f.planName(),f.name()); }

    @Transactional(readOnly=true)
    public Snapshot export(String scope) {
        check(Set.of("all","rooms","items").contains(scope));
        long owner=account.familyId();
        var inventory=scope.equals("rooms")?List.<Item>of():items.items(owner,null,null);
        var referenced=new HashSet<Long>();
        for(var item:inventory) if(item.roomId()!=null) referenced.add(item.roomId());
        var names=new HashMap<Long,String>();
        var locations=new ArrayList<RoomInput>();
        for(var room:rooms.rooms(owner)) {
            if(scope.equals("items") && !referenced.contains(room.id())) continue;
            names.put(room.id(),room.name());
            locations.add(new RoomInput(room.name(),room.description(),room.imageUrl()));
        }
        var furniture=new HashMap<Long,Place>();
        if(inventory.stream().anyMatch(i->i.furnitureId()!=null))
            for(var f:plans.furniture()) furniture.put(f.id(),place(f));
        var rows=new ArrayList<Row>();
        for(var item:inventory) rows.add(new Row(item.name(),item.description(),item.imageUrl(),item.quantity(),
                item.expiresOn(),names.get(item.roomId()),furniture.get(item.furnitureId())));
        // Inserts generate fresh IDs. Oldest first preserves the normal newest-first listing.
        Collections.reverse(locations);
        Collections.reverse(rows);
        return new Snapshot(FORMAT,1,locations,rows);
    }

    private static ResponseStatusException invalid() { return new ResponseStatusException(HttpStatus.BAD_REQUEST); }
    private static void check(boolean valid) { if(!valid) throw invalid(); }

    private static String text(JsonNode node,String field,int max,boolean required) {
        var value=node.path(field);
        if(!required && (value.isMissingNode() || value.isNull())) return null;
        check(value.isString());
        String s=value.asString();
        check(s.length()<=max && (!required || !s.isBlank()));
        return required?s.strip():s;
    }
    private static String image(JsonNode node) {
        String url=text(node,"imageUrl",2048,false);
        if(url==null || url.isBlank()) return null;
        try {
            URI uri=URI.create(url);
            check(("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getRawAuthority()!=null);
        } catch(IllegalArgumentException e) {throw invalid();}
        return url;
    }
    private static LocalDate expiry(JsonNode node) {
        String date=text(node,"expiresOn",10,false);
        if(date==null) return null;
        try {
            LocalDate parsed=LocalDate.parse(date);
            check(parsed.getYear()>=1000 && parsed.getYear()<=9999);
            return parsed;
        } catch(DateTimeParseException e) {throw invalid();}
    }

    // Validate the complete portable document before modifying any inventory.
    private static Snapshot parse(JsonNode file) {
        check(FORMAT.equals(file.path("format").asString("")) && file.path("version").isIntegralNumber()
                && file.path("version").canConvertToInt() && file.path("version").asInt()==1 && file.path("rooms").isArray() && file.path("items").isArray());
        var names=new HashSet<String>();
        var locations=new ArrayList<RoomInput>();
        for(var room:file.path("rooms")) {
            String name=text(room,"name",100,true);
            check(names.add(name));
            locations.add(new RoomInput(name,text(room,"description",2000,false),image(room)));
        }
        var rows=new ArrayList<Row>();
        for(var item:file.path("items")) {
            var quantity=item.path("quantity");
            check(quantity.isIntegralNumber() && quantity.canConvertToInt() && quantity.asInt()>0);
            check(!item.has("roomId") && !item.has("furnitureId"));
            String room=text(item,"room",100,false);
            check(room==null || names.contains(room));
            var f=item.path("furniture");
            Place furniture=f.isNull() || f.isMissingNode()?null:new Place(text(f,"plan",100,true),text(f,"name",100,true));
            rows.add(new Row(text(item,"name",100,true),text(item,"description",2000,false),image(item),
                    quantity.asInt(),expiry(item),room,furniture));
        }
        return new Snapshot(FORMAT,1,locations,rows);
    }

    private static Long match(List<Furniture> candidates,Long room) {
        if(candidates==null)return null;
        Long id=null;
        for(var candidate:candidates) {
            if(candidate.roomId()!=null && !candidate.roomId().equals(room)) continue;
            if(id!=null)return null;
            id=candidate.id();
        }
        return id;
    }

    @Transactional
    public Result restore(JsonNode file) {
        Snapshot data=parse(file);
        long owner=account.familyId();
        // Serialize simultaneous replays of the same backup for this account.
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,owner);
        boolean matchFurniture=data.items().stream().anyMatch(i->i.furniture()!=null);
        if(matchFurniture) db.queryForList("SELECT id FROM floor_plans WHERE owner_id=? ORDER BY id FOR UPDATE",
                Long.class,owner);
        var ids=new HashMap<String,Long>();
        for(var room:rooms.rooms(owner)) ids.put(room.name(),room.id());
        final int chunk=200;
        var missing=data.rooms().stream().filter(r->!ids.containsKey(r.name())).toList();
        int addedRooms=missing.size(),unmatched=0;
        for(int i=0;i<addedRooms;i+=chunk)
            rooms.insertBatch(owner,missing.subList(i,Math.min(i+chunk,addedRooms)));
        if(addedRooms>0) for(var room:rooms.rooms(owner)) ids.put(room.name(),room.id());
        var pending=new ArrayList<ItemMapper.BatchRow>();
        var places=new HashMap<Place,List<Furniture>>();
        if(matchFurniture)
            for(var f:plans.furniture()) places.computeIfAbsent(place(f),k->new ArrayList<>()).add(f);

        // Count identical rows instead of collapsing two legitimate identical batches into one.
        var existing=new HashMap<ItemInput,Integer>();
        if(!data.items().isEmpty()) for(var i:items.items(owner,null,null))
            existing.merge(new ItemInput(i.name(),i.description(),i.imageUrl()==null || i.imageUrl().isBlank()?null:i.imageUrl(),i.quantity(),i.expiresOn(),
                    i.roomId(),i.furnitureId()),1,Integer::sum);
        for(var row:data.items()) {
            Long room=ids.get(row.room());
            Long furniture=match(places.get(row.furniture()),room);
            var item=new ItemInput(row.name(),row.description(),row.imageUrl(),row.quantity(),row.expiresOn(),room,furniture);
            int count=existing.getOrDefault(item,0);
            if(count>0) {
                existing.put(item,count-1);
                continue;
            }
            if(row.furniture()!=null && furniture==null)unmatched++;
            pending.add(new ItemMapper.BatchRow(item));
        }
        int addedItems=pending.size();
        for(int i=0;i<addedItems;i+=chunk)
            items.insertLocated(owner,pending.subList(i,Math.min(i+chunk,addedItems)));
        events.added(ROOM_ADDED, missing.stream().map(r->ids.get(r.name())).toList());
        events.emit(ROOM_ADDED, addedRooms);
        events.added(ITEM_ADDED, pending.stream().map(row->row.id).toList());
        events.emit(ITEM_ADDED, addedItems);
        return new Result(addedRooms,data.rooms().size()-addedRooms,addedItems,data.items().size()-addedItems,unmatched);
    }
}
