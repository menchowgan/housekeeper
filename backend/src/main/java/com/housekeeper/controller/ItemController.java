package com.housekeeper.controller;

import com.housekeeper.dto.BatchDelete;
import com.housekeeper.dto.ItemInput;
import com.housekeeper.dto.StockEntry;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.housekeeper.model.Item;
import com.housekeeper.model.Assignment;
import com.housekeeper.services.StockQueries;
import com.housekeeper.services.ItemService;
import com.housekeeper.services.InventoryOperations;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Access(Access.Level.BASIC)
@RequestMapping("/api")
public class ItemController {
    private final ItemService service;

    private final StockQueries queries;

    private final InventoryOperations operations;
    private final com.housekeeper.services.StockStream stream;
    public ItemController(ItemService service, StockQueries queries, InventoryOperations operations,
                          com.housekeeper.services.StockStream stream) {
        this.stream=stream;
        this.operations=operations;
        this.queries=queries;
        this.service = service;
    }

    @GetMapping(value="/items/events",produces="text/event-stream")
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter events(
            jakarta.servlet.http.HttpSession session,jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering","no");
        return stream.subscribe(session);
    }

    @GetMapping("/items/overview")
    public StockQueries.Overview overview() { return queries.overview(); }

    @GetMapping("/items/page")
    public StockQueries.Page page(
            @RequestParam(defaultValue="1") @Positive int page,
            @RequestParam(defaultValue="30") @Positive @jakarta.validation.constraints.Max(100) int size,
            @RequestParam(required=false) @Positive Long roomId,
            @RequestParam(defaultValue="false") boolean unassigned,
            @RequestParam(required=false) @Positive Long furnitureId,
            @RequestParam(required=false) @Positive Long excludeFurniture,
            @RequestParam(defaultValue="") @Size(max=256) String q,
            @RequestParam(defaultValue="all") @jakarta.validation.constraints.Pattern(regexp="all|soon|late|due") String status,
            @RequestParam(defaultValue="false") boolean expiry) {
        return queries.page(page,size,roomId,unassigned,furnitureId,excludeFurniture,q,status,expiry);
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
    public Object createItem(@Valid @RequestBody ItemInput input,
            @RequestHeader(value="Idempotency-Key",required=false) UUID key) {
        return operations.once(key,"add",input,()->service.createItem(input));
    }

    public record Batch(@NotNull @Size(min=1, max=30) List<@NotNull @Valid StockEntry> items) {}

    @PostMapping("/items/batch")
    @ResponseStatus(HttpStatus.CREATED)
    public Object createBatch(@Valid @RequestBody Batch input,
            @RequestHeader(value="Idempotency-Key",required=false) UUID key) {
        return operations.once(key,"batch",input,()->service.createBatch(input.items()));
    }

    @PutMapping("/items/{id}")
    public Item updateItem(@PathVariable long id, @Valid @RequestBody ItemInput input) {
        return service.updateItem(id, input);
    }

    @PostMapping("/items/{id}/adjust")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void adjust(@PathVariable long id,@Valid @RequestBody com.housekeeper.dto.StockAdjustment input,
            @RequestHeader(value="Idempotency-Key",required=false) UUID key) {
        operations.once(key,"adjust/"+id,input,()->{service.adjust(id,input);return true;});
    }

    public record Delta(int delta) {}

    @PostMapping("/items/{id}/delta")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void increment(@PathVariable long id,@RequestBody Delta input,
            @RequestHeader("Idempotency-Key") UUID key) {
        operations.once(key,"delta/"+id,input,()->{service.increment(id,input.delta());return true;});
    }

    @PostMapping("/items/batch-delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMany(@Valid @RequestBody BatchDelete batch) { service.deleteMany(batch.ids()); }

    @DeleteMapping("/items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteItem(@PathVariable long id,@RequestParam(required=false) @Positive Long version) {
        service.deleteChecked(id,version);
    }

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
