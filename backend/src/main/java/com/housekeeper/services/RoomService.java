package com.housekeeper.services;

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
    private final CurrentAccount account;
    private final RoomMapper mapper;

    public RoomService(CurrentAccount account, RoomMapper mapper) {
        this.account = account;
        this.mapper = mapper;
    }

    public List<Room> rooms() { return mapper.rooms(account.id()); }
    public Room room(long id) { return required(mapper.room(account.id(), id)); }

    public Room createRoom(RoomInput input) {
        GeneratedKey key = new GeneratedKey();
        mapper.createRoom(account.id(), input, key);
        return room(key.id);
    }

    public Room updateRoom(long id, RoomInput input) {
        mapper.updateRoom(account.id(), id, input);
        return room(id);
    }

    public void deleteMany(java.util.Set<Long> ids) {
        // Roll back the whole batch if any record is missing or belongs to another account.
        if (mapper.deleteMany(account.id(), ids) != ids.size()) throw new ResourceNotFoundException();
    }

    public void deleteRoom(long id) {
        if (mapper.deleteRoom(account.id(), id) == 0) throw new ResourceNotFoundException();
    }
}
