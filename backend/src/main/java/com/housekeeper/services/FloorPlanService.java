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
    private final CurrentAccount account;
    private final FloorPlanMapper plans;
    private final FloorPlanElementMapper elements;
    private final RoomMapper rooms;
    private final ItemMapper items;

    public FloorPlanService(CurrentAccount account, FloorPlanMapper plans, FloorPlanElementMapper elements, RoomMapper rooms, ItemMapper items) {
        this.account = account;
        this.plans = plans;
        this.elements = elements;
        this.rooms = rooms;
        this.items = items;
    }

    public List<FloorPlan> list() { return plans.list(account.id()); }

    public FloorPlan get(long id) {
        FloorPlan plan = required(plans.get(account.id(), id));
        plan.elements = elements.list(id);
        return plan;
    }

    public FloorPlan current() {
        Long id = plans.defaultId(account.id());
        return id == null ? null : get(id);
    }

    private void check(long id, int changed) {
        if (changed == 0) {
            required(plans.get(account.id(), id));
            throw new OptimisticLockingFailureException("Stale floor plan");
        }
    }

    private void setDefault(long id) {
        plans.unsetOthers(account.id(), id);
        plans.makeDefault(account.id(), id);
    }

    public FloorPlan create(FloorPlanInput input) {
        boolean first = plans.lockIds(account.id()).isEmpty();
        GeneratedKey key = new GeneratedKey();
        plans.create(account.id(), input, key);
        if (first || Boolean.TRUE.equals(input.isDefault())) setDefault(key.id);
        return get(key.id);
    }

    public FloorPlan update(long id, FloorPlanInput input) {
        plans.lockIds(account.id());
        check(id, plans.update(account.id(), id, input));
        if (Boolean.TRUE.equals(input.isDefault())) setDefault(id);
        return get(id);
    }

    public void delete(long id, int version) {
        List<Long> ids = plans.lockIds(account.id());
        check(id, plans.delete(account.id(), id, version));
        if (plans.defaultId(account.id()) == null) {
            ids.stream().filter(other -> other != id).findFirst().ifPresent(other -> plans.makeDefault(account.id(), other));
        }
    }

    public FloorPlan save(long id, FloorPlanLayoutInput p) {
        check(id, plans.save(account.id(), id, p));
        validate(p);
        replaceElements(id, p.elements());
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

    public List<Furniture> furniture() {
        List<Furniture> result = new ArrayList<>();
        for (var plan : list()) {
            var shapes = elements.list(plan.id);
            var areas = roomAreas(shapes);
            for (var e : shapes) {
                if (named(e)) result.add(new Furniture(e.furnitureId(), e.label().strip(),
                        plan.id, plan.name, containingRoom(e, areas)));
            }
        }
        return result;
    }

    public Long furnitureRoom(long furnitureId) {
        long plan = required(elements.lockPlan(account.id(), furnitureId));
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
            elements.updateFurniture(id, e, i);
            if (!named(e)) {
                items.emptyFurniture(key);
                continue;
            }
            var room = containingRoom(e, after);
            if (!Objects.equals(room, containingRoom(existing.get(key), before))) {
                items.clearFurnitureRoom(key);
                if (room != null) items.setFurnitureRoom(key, room);
            }
        }
        elements.clearExcept(id, retained);
        if (!added.isEmpty()) elements.insert(id, added);
    }

    public static class InvalidLayout extends RuntimeException {}

    private void validate(FloorPlanLayoutInput p) {
        String image = p.backgroundImage();
        if (image != null && !image.startsWith("data:image/jpeg;base64,")
                && !image.startsWith("data:image/png;base64,")) throw new InvalidLayout();
        Set<Long> available = new HashSet<>();
        rooms.rooms(account.id()).forEach(room -> available.add(room.id()));
        List<Area> occupied = new ArrayList<>();
        for (FloorPlanElement e : p.elements()) {
            boolean room = e.elementType().equals("ROOM");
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
