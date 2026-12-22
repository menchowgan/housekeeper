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
    private final FloorPlanMapper plans;
    private final FloorPlanElementMapper elements;
    private final RoomMapper rooms;

    public FloorPlanService(FloorPlanMapper plans, FloorPlanElementMapper elements, RoomMapper rooms) {
        this.plans = plans;
        this.elements = elements;
        this.rooms = rooms;
    }

    public List<FloorPlan> list() { return plans.list(); }

    public FloorPlan get(long id) {
        FloorPlan plan = required(plans.get(id));
        plan.elements = elements.list(id);
        return plan;
    }

    public FloorPlan current() {
        Long id = plans.defaultId();
        return id == null ? null : get(id);
    }

    private void check(long id, int changed) {
        if (changed == 0) {
            required(plans.get(id));
            throw new OptimisticLockingFailureException("Stale floor plan");
        }
    }

    private void setDefault(long id) {
        plans.unsetOthers(id);
        plans.makeDefault(id);
    }

    public FloorPlan create(FloorPlanInput input) {
        boolean first = plans.lockIds().isEmpty();
        GeneratedKey key = new GeneratedKey();
        plans.create(input, key);
        if (first || Boolean.TRUE.equals(input.isDefault())) setDefault(key.id);
        return get(key.id);
    }

    public FloorPlan update(long id, FloorPlanInput input) {
        plans.lockIds();
        check(id, plans.update(id, input));
        if (Boolean.TRUE.equals(input.isDefault())) setDefault(id);
        return get(id);
    }

    public void delete(long id, int version) {
        List<Long> ids = plans.lockIds();
        check(id, plans.delete(id, version));
        if (plans.defaultId() == null) {
            ids.stream().filter(other -> other != id).findFirst().ifPresent(plans::makeDefault);
        }
    }

    public FloorPlan save(long id, FloorPlanLayoutInput p) {
        check(id, plans.save(id, p));
        validate(p);
        elements.clear(id);
        if (!p.elements().isEmpty()) elements.insert(id, p.elements());
        return get(id);
    }

    public static class InvalidLayout extends RuntimeException {}

    private void validate(FloorPlanLayoutInput p) {
        String image = p.backgroundImage();
        if (image != null && !image.startsWith("data:image/jpeg;base64,")
                && !image.startsWith("data:image/png;base64,")) throw new InvalidLayout();
        Set<Long> available = new HashSet<>();
        rooms.rooms().forEach(room -> available.add(room.id()));
        List<Area> occupied = new ArrayList<>();
        for (FloorPlanElement e : p.elements()) {
            boolean room = e.elementType().equals("ROOM");
            if (e.x()+e.width()>p.canvasWidth() || e.y()+e.height()>p.canvasHeight()
                    || (e.roomId()!=null && (!room || !available.contains(e.roomId())))
                    || (e.points()!=null && !room)) throw new InvalidLayout();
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
