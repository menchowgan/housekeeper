package com.housekeeper.controller;

import com.housekeeper.dto.BatchDelete;
import com.housekeeper.dto.RoomInput;
import com.housekeeper.model.Room;
import com.housekeeper.services.RoomService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Access(Access.Level.BASIC)
@RequestMapping("/api")
public class RoomController {
    private final RoomService service;

    public RoomController(RoomService service) {
        this.service = service;
    }

    @GetMapping("/rooms")
    public List<Room> rooms() { return service.rooms(); }

    @GetMapping("/rooms/{id}")
    public Room room(@PathVariable long id) { return service.room(id); }

    @PostMapping("/rooms")
    @ResponseStatus(HttpStatus.CREATED)
    public Room createRoom(@Valid @RequestBody RoomInput input) { return service.createRoom(input); }

    @PutMapping("/rooms/{id}")
    public Room updateRoom(@PathVariable long id, @Valid @RequestBody RoomInput input) {
        return service.updateRoom(id, input);
    }

    @PostMapping("/rooms/batch-delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMany(@Valid @RequestBody BatchDelete batch) { service.deleteMany(batch.ids()); }

    @DeleteMapping("/rooms/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRoom(@PathVariable long id) { service.deleteRoom(id); }
}
