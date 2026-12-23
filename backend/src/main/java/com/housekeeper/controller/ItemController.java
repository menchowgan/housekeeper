package com.housekeeper.controller;

import com.housekeeper.dto.ItemInput;
import com.housekeeper.model.Item;
import com.housekeeper.model.Assignment;
import com.housekeeper.services.ItemService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ItemController {
    private final ItemService service;

    public ItemController(ItemService service) {
        this.service = service;
    }

    @GetMapping("/items")
    public List<Item> items(@RequestParam(required = false) Long roomId,
                            @RequestParam(required = false) Long furnitureId) {
        return service.items(roomId, furnitureId);
    }

    @GetMapping("/items/{id}")
    public Item item(@PathVariable long id) { return service.item(id); }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    public Item createItem(@Valid @RequestBody ItemInput input) { return service.createItem(input); }

    @PutMapping("/items/{id}")
    public Item updateItem(@PathVariable long id, @Valid @RequestBody ItemInput input) {
        return service.updateItem(id, input);
    }

    @DeleteMapping("/items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteItem(@PathVariable long id) { service.deleteItem(id); }

    @GetMapping("/items/{id}/room")
    public Assignment assignment(@PathVariable long id) { return service.assignment(id); }

    @PutMapping("/items/{id}/room/{roomId}")
    public Assignment assign(@PathVariable long id, @PathVariable @Positive long roomId) {
        return service.assign(id, roomId);
    }

    @DeleteMapping("/items/{id}/room")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unassign(@PathVariable long id) { service.unassign(id); }
}
