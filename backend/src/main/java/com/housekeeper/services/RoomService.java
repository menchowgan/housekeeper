package com.housekeeper.services;

import static com.housekeeper.services.PluginEvent.Kind.*;
import static com.housekeeper.services.ResourceNotFoundException.required;

import com.housekeeper.dto.RoomInput;
import com.housekeeper.model.Room;
import com.housekeeper.mappers.GeneratedKey;
import com.housekeeper.mappers.RoomMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RoomService {
    private final PluginEvents events;
    private final CurrentAccount account;
    private final RoomMapper mapper;
    private final com.housekeeper.mappers.ItemMapper items;

    public RoomService(CurrentAccount account, RoomMapper mapper, PluginEvents events, com.housekeeper.mappers.ItemMapper items) {
        this.items=items;
        this.events = events;
        this.account = account;
        this.mapper = mapper;
    }

    public List<Room> rooms() { return mapper.rooms(account.familyId()); }
    public Room room(long id) { return required(mapper.room(account.familyId(), id)); }

    void createRooms(List<RoomInput> inputs) {
        for(int i=0;i<inputs.size();i+=200)
            mapper.insertBatch(account.familyId(),inputs.subList(i,Math.min(i+200,inputs.size())));
        events.emit(ROOM_ADDED,inputs.size());
    }

    void imported(List<RoomInput> inputs, java.util.Map<String,Long> ids) {
        events.added(ROOM_ADDED,inputs.stream().map(r->ids.get(r.name())).toList());
    }

    public Room createRoom(RoomInput input) {
        GeneratedKey key = new GeneratedKey();
        mapper.createRoom(account.familyId(), input, key);
        events.added(ROOM_ADDED, List.of(key.id));
        events.emit(ROOM_ADDED, 1);
        return room(key.id);
    }

    public Room updateRoom(long id, RoomInput input) {
        var finish=events.beforeChange(ROOM_UPDATED, List.of(id));
        mapper.updateRoom(account.familyId(), id, input);
        finish.run();
        events.emit(ROOM_UPDATED, 1);
        return room(id);
    }

    public void deleteMany(java.util.Set<Long> ids) {
        var finish=events.beforeChange(ROOM_REMOVED, ids);
        // Roll back the whole batch if any record is missing or belongs to another account.
        mapper.bumpBoundPlans(account.familyId(), ids);
        items.bumpRooms(account.familyId(),ids);
        if (mapper.deleteMany(account.familyId(), ids) != ids.size()) throw new ResourceNotFoundException();
        finish.run();
        events.emit(ROOM_REMOVED, ids.size());
    }

    public void deleteRoom(long id) {
        var finish=events.beforeChange(ROOM_REMOVED, List.of(id));
        mapper.bumpBoundPlans(account.familyId(), java.util.Set.of(id));
        items.bumpRooms(account.familyId(),java.util.Set.of(id));
        if (mapper.deleteRoom(account.familyId(), id) == 0) throw new ResourceNotFoundException();
        finish.run();
        events.emit(ROOM_REMOVED, 1);
    }
}
