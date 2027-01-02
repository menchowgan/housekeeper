package com.housekeeper.services;

import static com.housekeeper.services.ResourceNotFoundException.required;

import com.housekeeper.dto.*;
import com.housekeeper.mappers.*;
import com.housekeeper.model.*;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.*;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class FloorPlanService {
    private final org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc;
    private final CurrentAccount account;
    private final PluginEvents events;
    private final FloorPlanMapper plans;
    private final FloorPlanElementMapper elements;
    private final RoomMapper rooms;
    private final ItemMapper items;

    public FloorPlanService(CurrentAccount account, FloorPlanMapper plans, FloorPlanElementMapper elements, RoomMapper rooms, ItemMapper items, org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc, PluginEvents events) {
        this.events=events;
        this.jdbc=jdbc;
        this.account = account;
        this.plans = plans;
        this.elements = elements;
        this.rooms = rooms;
        this.items = items;
    }

    public List<FloorPlan> list() { return plans.list(account.familyId()); }

    // Fetch backgrounds once per plan, separately from the many element rows.
    List<FloorPlan> layouts(Set<String> names) {
        if(names!=null && names.isEmpty()) return List.of();
        var result=plans.layouts(account.familyId(),names);
        if(result.isEmpty()) return result;
        var byId=new HashMap<Long,FloorPlan>();
        for(var plan:result) {
            plan.elements=new ArrayList<>();
            byId.put(plan.id,plan);
        }
        jdbc.query("""
                SELECT e.floor_plan_id,e.room_id,e.element_type,e.x,e.y,e.width,e.height,e.fill_color,
                       e.border_color,e.label,e.points,CASE WHEN e.element_type='FURNITURE' THEN e.id END,
                       e.furniture_style,e.quarter_turns,e.floor_material
                FROM floor_plan_elements e JOIN floor_plans p ON p.id=e.floor_plan_id
                WHERE p.owner_id=:owner AND p.id IN (:ids) ORDER BY e.floor_plan_id,e.z_index
                """,Map.of("owner",account.familyId(),"ids",byId.keySet()),r->{
            byId.get(r.getLong(1)).elements.add(new FloorPlanElement(r.getObject(2,Long.class),r.getString(3),
                    r.getInt(4),r.getInt(5),r.getInt(6),r.getInt(7),r.getString(8),r.getString(9),
                    r.getString(10),r.getString(11),r.getObject(12,Long.class),r.getString(13),r.getObject(14,Integer.class),r.getString(15)));
        });
        return result;
    }

    public FloorPlan get(long id) {
        FloorPlan plan = required(plans.get(account.familyId(), id));
        plan.elements = elements.list(id);
        return plan;
    }

    public FloorPlan current() {
        Long id = plans.defaultId(account.familyId());
        return id == null ? null : get(id);
    }

    private void check(long id, int changed) {
        if (changed == 0) {
            required(plans.get(account.familyId(), id));
            throw new OptimisticLockingFailureException("Stale floor plan");
        }
    }

    private void setDefault(long id) {
        plans.unsetOthers(account.familyId(), id);
        plans.makeDefault(account.familyId(), id);
    }

    public FloorPlan create(FloorPlanInput input) {
        boolean first = plans.lockIds(account.familyId()).isEmpty();
        GeneratedKey key = new GeneratedKey();
        plans.create(account.familyId(), input, key);
        if (first || Boolean.TRUE.equals(input.isDefault())) setDefault(key.id);
        events.locationsChanged();
        return get(key.id);
    }

    public FloorPlan update(long id, FloorPlanInput input) {
        plans.lockIds(account.familyId());
        check(id, plans.update(account.familyId(), id, input));
        if (Boolean.TRUE.equals(input.isDefault())) setDefault(id);
        events.locationsChanged();
        return get(id);
    }

    public void delete(long id, int version) {
        List<Long> ids = plans.lockIds(account.familyId());
        var finish=events.beforeRelocation(FamilyPlugin.Location.PLAN,List.of(id));
        items.bumpPlan(account.familyId(),id);
        check(id, plans.delete(account.familyId(), id, version));
        finish.run();
        events.locationsChanged();
        if (plans.defaultId(account.familyId()) == null) {
            ids.stream().filter(other -> other != id).findFirst().ifPresent(other -> plans.makeDefault(account.familyId(), other));
        }
    }

    public FloorPlan save(long id, FloorPlanLayoutInput p) {
        check(id, plans.save(account.familyId(), id, p));
        validate(p);
        replaceElements(id, p.elements());
        events.locationsChanged();
        return get(id);
    }

    private boolean named(FloorPlanElement e) {
        return "FURNITURE".equals(e.elementType()) && e.label() != null && !e.label().isBlank();
    }

    private Map<Long, Area> roomAreas(List<FloorPlanElement> shapes) {
        Map<Long, Area> result = new LinkedHashMap<>();
        for (var e : shapes) {
            if (e.roomId() != null)
                result.computeIfAbsent(e.roomId(), key -> new Area()).add(area(e));
        }
        return result;
    }

    private Long containingRoom(FloorPlanElement e, Map<Long, Area> areas) {
        for (var room : areas.entrySet()) {
            if (room.getValue().contains(e.x() + e.width()/2.0, e.y() + e.height()/2.0))
                return room.getKey();
        }
        return null;
    }

    private record Part(long plan,String name,FloorPlanElement shape) {}

    // Read all relevant room polygons and furniture together. Lock plans in a stable order
    // for batches so a concurrent layout edit cannot move a requested cabinet mid-insert.
    private List<Furniture> furniture(Set<Long> requested) {
        var params=new HashMap<String,Object>();
        params.put("owner",account.familyId());
        String restrict="";
        if (requested!=null) {
            if (requested.isEmpty()) return List.of();
            params.put("ids",requested);
            var ids=jdbc.queryForList("""
                SELECT p.id FROM floor_plans p
                JOIN floor_plan_elements e ON e.floor_plan_id=p.id
                WHERE p.owner_id=:owner AND e.id IN (:ids) AND e.element_type='FURNITURE'
                ORDER BY p.id FOR UPDATE
                """,params,Long.class);
            if (ids.size()!=requested.size()) throw new ResourceNotFoundException();
            params.put("plans",new LinkedHashSet<>(ids));
            restrict=" AND p.id IN (:plans) AND (e.room_id IS NOT NULL OR e.id IN (:ids))";
        }
        var rows=jdbc.query("""
            SELECT p.id,p.name,e.room_id,e.element_type,e.x,e.y,e.width,e.height,e.label,e.points,e.id
            FROM floor_plans p JOIN floor_plan_elements e ON e.floor_plan_id=p.id
            WHERE p.owner_id=:owner AND (e.room_id IS NOT NULL OR e.element_type='FURNITURE')
            """+restrict+" ORDER BY p.id,e.z_index"+(requested!=null?" FOR UPDATE":""),params,
            (r,n)->new Part(r.getLong(1),r.getString(2),new FloorPlanElement(
                    r.getObject(3,Long.class),r.getString(4),r.getInt(5),r.getInt(6),r.getInt(7),r.getInt(8),
                    null,null,r.getString(9),r.getString(10),r.getLong(11),null,null,null)));
        Map<Long,List<FloorPlanElement>> groups=new LinkedHashMap<>();
        for (var row:rows) groups.computeIfAbsent(row.plan(),k->new ArrayList<>()).add(row.shape());
        var areas=new HashMap<Long,Map<Long,Area>>();
        groups.forEach((key,shapes)->areas.put(key,roomAreas(shapes)));
        var result=new ArrayList<Furniture>();
        for (var row:rows) {
            var e=row.shape();
            if (named(e)) result.add(new Furniture(e.furnitureId(),e.label().strip(),
                    row.plan(),row.name(),containingRoom(e,areas.get(row.plan()))));
        }
        return result;
    }

    public List<Furniture> furniture() { return furniture(null); }

    public Map<Long,Furniture> lockFurniture(Set<Long> ids) {
        Map<Long,Furniture> result=new HashMap<>();
        for (var f:furniture(ids)) result.put(f.id(),f);
        if (!result.keySet().equals(ids)) throw new ResourceNotFoundException();
        return result;
    }

    public Long furnitureRoom(long furnitureId) {
        long plan = required(elements.lockPlan(account.familyId(), furnitureId));
        var shapes = elements.list(plan);
        var target = shapes.stream().filter(e -> named(e) && Objects.equals(e.furnitureId(), furnitureId))
                .findFirst().orElseThrow(ResourceNotFoundException::new);
        return containingRoom(target, roomAreas(shapes));
    }

    // Keep furniture rows stable across reorder, rename, resize and move.
    private void replaceElements(long id, List<FloorPlanElement> shapes) {
        var previous = elements.list(id);
        Map<Long, FloorPlanElement> existing = new HashMap<>();
        for (var e : previous) if (e.furnitureId()!=null) existing.put(e.furnitureId(), e);
        Set<Long> retained = new HashSet<>();
        List<FloorPlanElementMapper.Placement> added = new ArrayList<>();
        var changed=new ArrayList<FloorPlanElementMapper.Placement>();
        var emptied=new HashSet<Long>();
        var moved=new HashSet<Long>();
        var destinations=new HashMap<Long,Long>();
        var before = roomAreas(previous);
        var after = roomAreas(shapes);
        for (int i=0; i<shapes.size(); i++) {
            var e = shapes.get(i);
            Long key = e.furnitureId();
            if (key == null) {
                added.add(new FloorPlanElementMapper.Placement(e, i));
                continue;
            }
            if (!"FURNITURE".equals(e.elementType()) || !existing.containsKey(key) || !retained.add(key))
                throw new InvalidLayout();
            if(i>=previous.size() || !e.equals(previous.get(i)))
                changed.add(new FloorPlanElementMapper.Placement(e,i));
            if (!named(e)) {
                emptied.add(key);
                continue;
            }
            var room = containingRoom(e, after);
            if (!Objects.equals(room, containingRoom(existing.get(key), before))) {
                moved.add(key);
                if (room != null) destinations.put(key,room);
            }
        }
        var affected=new HashSet<>(existing.keySet());
        affected.removeAll(retained);
        affected.addAll(moved);
        affected.addAll(emptied);
        var finish=events.beforeRelocation(FamilyPlugin.Location.FURNITURE,affected);
        if(!affected.isEmpty()) items.bumpFurniture(account.familyId(),affected);
        if(!changed.isEmpty()) elements.updateFurniture(id,changed);
        if(!emptied.isEmpty()) items.emptyFurniture(emptied);
        if(!moved.isEmpty()) items.clearFurnitureRoom(moved);
        if(!destinations.isEmpty()) items.setFurnitureRoom(destinations);
        elements.clearExcept(id, retained);
        finish.run();
        if (!added.isEmpty()) elements.insert(id, added);
    }

    public static class InvalidLayout extends RuntimeException {}

    private void validate(FloorPlanLayoutInput p) {
        String image = p.backgroundImage();
        if (image != null && !image.startsWith("data:image/jpeg;base64,")
                && !image.startsWith("data:image/png;base64,")) throw new InvalidLayout();
        Set<Long> available = new HashSet<>();
        rooms.rooms(account.familyId()).forEach(room -> available.add(room.id()));
        List<Area> occupied = new ArrayList<>();
        for (FloorPlanElement e : p.elements()) {
            boolean room = e.elementType().equals("ROOM");
            if (!room && e.floorMaterial()!=null) throw new InvalidLayout();
            boolean perimeter = e.elementType().equals("WALL") && e.points() != null;
            if ((e.furnitureStyle()!=null || e.quarterTurns()!=null) && !"FURNITURE".equals(e.elementType()))
                throw new InvalidLayout();
            if (e.x()+e.width()>p.canvasWidth() || e.y()+e.height()>p.canvasHeight()
                    || (e.roomId()!=null && (!room || !available.contains(e.roomId())))
                    || (e.points()!=null && !room && !perimeter)) throw new InvalidLayout();
            // An outline encloses rooms without occupying its interior.
            if (perimeter) {
                if (area(e).isEmpty()) throw new InvalidLayout();
                continue;
            }
            if (!room && !e.elementType().equals("CORRIDOR")) continue;
            Area shape = area(e);
            if (shape.isEmpty()) throw new InvalidLayout();
            for (Area other : occupied) {
                if (!shape.getBounds2D().intersects(other.getBounds2D())) continue;
                Area overlap = new Area(other);
                overlap.intersect(shape);
                if (!overlap.isEmpty()) throw new InvalidLayout();
            }
            occupied.add(shape);
        }
    }

    // Polygon vertices use 0..1000 coordinates relative to the element's bounding box.
    private Area area(FloorPlanElement e) {
        if (e.points()==null) return new Area(new Rectangle2D.Double(e.x(), e.y(), e.width(), e.height()));
        String[] vertices = e.points().split(" ");
        if (vertices.length<3 || vertices.length>100) throw new InvalidLayout();
        Path2D path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        for (int i=0; i<vertices.length; i++) {
            if (!vertices[i].matches("[0-9]{1,4},[0-9]{1,4}")) throw new InvalidLayout();
            String[] pair = vertices[i].split(",");
            int x = Integer.parseInt(pair[0]), y = Integer.parseInt(pair[1]);
            if (x>1000 || y>1000) throw new InvalidLayout();
            double px = e.x()+e.width()*x/1000.0, py = e.y()+e.height()*y/1000.0;
            if (i==0) path.moveTo(px,py);
            else path.lineTo(px,py);
        }
        path.closePath();
        return new Area(path);
    }
}
