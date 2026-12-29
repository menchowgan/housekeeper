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
        FloorPlanElement resolve(Map<String,Long> ids) {
            if (room != null && !ids.containsKey(room)) throw new FloorPlanService.InvalidLayout();
            return new FloorPlanElement(room == null ? null : ids.get(room),elementType,x,y,width,height,
                fillColor,borderColor,label,points,null,furnitureStyle,quarterTurns);
        }
    }
    public record Result(long planId,int addedPlans,int skippedPlans,int addedRooms,int reusedRooms) {}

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
        int added=0;
        long selected=0;
        for (var p:input.plans()) {
            var found=matches.get(p.withoutDefault());
            if (found!=null && !found.isEmpty()) {
                long id=found.remove();
                if (selected==0) selected=id;
                continue;
            }
            var plan=plans.create(new FloorPlanInput(p.name(),p.description(),previous.isEmpty() && p.primary(),null));
            var layout=new FloorPlanLayoutInput(plan.version,p.canvasWidth(),p.canvasHeight(),p.backgroundColor(),
                p.backgroundImage(),p.elements().stream().map(e -> e.resolve(ids)).toList());
            if (!validator.validate(layout).isEmpty()) throw new FloorPlanService.InvalidLayout();
            plans.save(plan.id,layout);
            if (added++==0 || p.primary()) selected=plan.id;
        }
        return new Result(selected,added,input.plans().size()-added,created,ids.size()-created);
    }
}
