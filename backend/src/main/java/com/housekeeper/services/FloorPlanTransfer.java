package com.housekeeper.services;

import com.housekeeper.dto.*;
import com.housekeeper.model.*;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FloorPlanTransfer {
    public record Document(@NotNull @Pattern(regexp="housekeeper[.]floor-plans") String format,
        @Min(1) @Max(1) int version, @NotNull List<@NotNull @Valid RoomInput> rooms,
        @NotEmpty List<@NotNull @Valid Layout> plans) {}
    public record Layout(@NotBlank @Size(max=100) String name, @Size(max=500) String description,
        boolean primary, int canvasWidth, int canvasHeight, String backgroundColor,
        @Size(max=1500000) String backgroundImage, @NotNull @Size(max=500) List<@NotNull @Valid Piece> elements) {
        Layout withoutDefault() {
            return new Layout(name,description,false,canvasWidth,canvasHeight,backgroundColor,backgroundImage,elements);
        }
    }
    public record Piece(String room, String elementType, int x, int y, int width, int height,
        String fillColor, String borderColor, String label, String points, String furnitureStyle, Integer quarterTurns) {
        Piece withRoom(String name) {
            return new Piece(name,elementType,x,y,width,height,fillColor,borderColor,label,points,furnitureStyle,quarterTurns);
        }
        FloorPlanElement resolve(Map<String,Long> ids, Long furnitureId) {
            if (room != null && !ids.containsKey(room)) throw new FloorPlanService.InvalidLayout();
            return new FloorPlanElement(room == null ? null : ids.get(room),elementType,x,y,width,height,
                fillColor,borderColor,label,points,furnitureId,furnitureStyle,quarterTurns);
        }
    }
    public record Result(long planId,int addedPlans,int skippedPlans,int repairedPlans,int addedRooms,int reusedRooms) {}

    private final FloorPlanService plans;
    private final RoomService rooms;
    private final Validator validator;
    private final CurrentAccount account;
    private final JdbcTemplate db;

    public FloorPlanTransfer(FloorPlanService plans, RoomService rooms, Validator validator,
                             CurrentAccount account, JdbcTemplate db) {
        this.plans=plans;
        this.rooms=rooms;
        this.validator=validator;
        this.account=account;
        this.db=db;
    }

    private Layout snapshot(FloorPlan p, Map<Long,RoomInput> locations) {
        var pieces=p.elements.stream().map(e -> new Piece(
            e.roomId()==null ? null : locations.get(e.roomId()).name(),e.elementType(),e.x(),e.y(),
            e.width(),e.height(),e.fillColor(),e.borderColor(),e.label(),e.points(),e.furnitureStyle(),e.quarterTurns()
        )).toList();
        return new Layout(p.name,p.description,p.isDefault,p.canvasWidth,p.canvasHeight,
            p.backgroundColor,p.backgroundImage,pieces);
    }

    private Map<Long,RoomInput> locations() {
        Map<Long,RoomInput> result=new LinkedHashMap<>();
        for (var r:rooms.rooms()) result.put(r.id(),new RoomInput(r.name(),r.description(),r.imageUrl()));
        return result;
    }

    @Transactional(readOnly=true)
    public Document exportPlans(Long id) {
        var locations=locations();
        var layouts=id==null ? plans.list().stream().map(p -> snapshot(plans.get(p.id),locations)).toList()
                             : List.of(snapshot(plans.get(id),locations));
        Set<String> used=new HashSet<>();
        for (var p:layouts) for (var piece:p.elements()) used.add(piece.room());
        return new Document("housekeeper.floor-plans",1,
            locations.values().stream().filter(r -> used.contains(r.name())).toList(),layouts);
    }

    // Only fill missing room links. Never replace another binding or infer a room by position alone.
    private boolean canRepair(Layout saved, Layout incoming) {
        if (saved.elements().size()!=incoming.elements().size()) return false;
        var restored=new ArrayList<Piece>();
        for (int i=0; i<saved.elements().size(); i++) {
            var e=saved.elements().get(i);
            if ("ROOM".equals(e.elementType()) && e.room()==null)
                e=e.withRoom(incoming.elements().get(i).room());
            restored.add(e);
        }
        return new Layout(saved.name(),saved.description(),false,saved.canvasWidth(),saved.canvasHeight(),
            saved.backgroundColor(),saved.backgroundImage(),restored).equals(incoming.withoutDefault());
    }

    @Transactional
    public Result restore(Document input) {
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,account.id());
        db.queryForList("SELECT id FROM floor_plans WHERE owner_id=? ORDER BY id FOR UPDATE",Long.class,account.id());
        var locations=locations();
        Map<String,Long> existing=new HashMap<>(), ids=new HashMap<>();
        locations.forEach((id,r) -> existing.put(r.name(),id));
        int created=0;
        for (var room:input.rooms()) {
            if (ids.containsKey(room.name())) throw new FloorPlanService.InvalidLayout();
            Long id=existing.get(room.name());
            if (id==null) {
                id=rooms.createRoom(room).id();
                created++;
            }
            ids.put(room.name(),id);
        }
        var previous=plans.list();
        // Match each saved plan at most once, even when a backup contains identical copies.
        Map<Layout,Deque<Long>> matches=new HashMap<>();
        Set<String> names=new HashSet<>();
        input.plans().forEach(p -> names.add(p.name()));
        for (var p:previous) if (names.contains(p.name)) {
            var key=snapshot(plans.get(p.id),locations).withoutDefault();
            matches.computeIfAbsent(key,k -> new ArrayDeque<>()).add(p.id);
        }
        Map<String,Integer> incomingCounts=new HashMap<>(), savedCounts=new HashMap<>();
        input.plans().forEach(p -> incomingCounts.merge(p.name(),1,Integer::sum));
        previous.forEach(p -> savedCounts.merge(p.name,1,Integer::sum));
        int added=0, repaired=0;
        long selected=0;
        for (var p:input.plans()) {
            var found=matches.get(p.withoutDefault());
            if (found!=null && !found.isEmpty()) {
                long id=found.remove();
                if (selected==0) selected=id;
                continue;
            }
            FloorPlan target=null;
            if (incomingCounts.get(p.name())==1 && savedCounts.getOrDefault(p.name(),0)==1) {
                for (var entry:matches.entrySet()) {
                    if (entry.getKey().name().equals(p.name()) && canRepair(entry.getKey(),p)) {
                        target=plans.get(entry.getValue().remove());
                        break;
                    }
                }
            }
            if (target==null) {
                target=plans.create(new FloorPlanInput(p.name(),p.description(),previous.isEmpty() && p.primary(),null));
                added++;
            } else {
                repaired++;
            }
            var elements=new ArrayList<FloorPlanElement>();
            for (int i=0; i<p.elements().size(); i++) {
                Long furnitureId=target.elements.isEmpty() ? null : target.elements.get(i).furnitureId();
                elements.add(p.elements().get(i).resolve(ids,furnitureId));
            }
            var layout=new FloorPlanLayoutInput(target.version,p.canvasWidth(),p.canvasHeight(),p.backgroundColor(),
                p.backgroundImage(),elements);
            if (!validator.validate(layout).isEmpty()) throw new FloorPlanService.InvalidLayout();
            plans.save(target.id,layout);
            if (added+repaired==1 || p.primary()) selected=target.id;
        }
        return new Result(selected,added,input.plans().size()-added-repaired,repaired,created,ids.size()-created);
    }
}
