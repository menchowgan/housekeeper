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
    private final RoomMapper mapper;

    public RoomService(RoomMapper mapper) {
        this.mapper = mapper;
    }

    public List<Room> rooms() { return mapper.rooms(); }
    public Room room(long id) { return required(mapper.room(id)); }

    public Room createRoom(RoomInput input) {
        GeneratedKey key = new GeneratedKey();
        mapper.createRoom(input, key);
        return room(key.id);
    }

    public Room updateRoom(long id, RoomInput input) {
        mapper.updateRoom(id, input);
        return room(id);
    }

    public void deleteRoom(long id) {
        if (mapper.deleteRoom(id) == 0) throw new ResourceNotFoundException();
    }
}
