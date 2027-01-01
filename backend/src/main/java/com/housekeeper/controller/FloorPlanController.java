package com.housekeeper.controller;

import com.housekeeper.dto.*;
import com.housekeeper.model.FloorPlan;
import com.housekeeper.model.Furniture;
import com.housekeeper.services.FloorPlanService;
import com.housekeeper.services.FloorPlanCache;
import com.housekeeper.services.FloorPlanTransfer;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@Access(Access.Level.BASIC)
@RequestMapping("/api/floor-plans")
public class FloorPlanController {
    private final FloorPlanService service;

    private final FloorPlanTransfer transfer;
    private final FloorPlanCache cache;

    public FloorPlanController(FloorPlanService service, FloorPlanTransfer transfer, FloorPlanCache cache) {
        this.cache = cache;
        this.service = service;
        this.transfer = transfer;
    }

    @GetMapping("/export")
    public FloorPlanTransfer.Document exportPlans(@RequestParam(required=false) Long id) {
        return transfer.exportPlans(id);
    }

    @PostMapping("/import")
    public FloorPlanTransfer.Result restore(@Valid @RequestBody FloorPlanTransfer.Document input) {
        return transfer.restore(input);
    }

    @GetMapping
    public List<FloorPlan> list() { return service.list(); }

    @GetMapping("/furniture")
    public List<Furniture> furniture() { return service.furniture(); }

    @GetMapping("/default")
    public ResponseEntity<FloorPlan> current() {
        FloorPlan plan = cache.read(null);
        return plan == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(plan);
    }

    @GetMapping("/{id}")
    public FloorPlan get(@PathVariable long id) { return cache.read(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FloorPlan create(@Valid @RequestBody FloorPlanInput input) { return service.create(input); }

    @PutMapping("/{id}")
    public FloorPlan update(@PathVariable long id, @Valid @RequestBody FloorPlanInput input) {
        return service.update(id, input);
    }

    @PutMapping("/{id}/layout")
    public FloorPlan save(@PathVariable long id, @Valid @RequestBody FloorPlanLayoutInput input) {
        return service.save(id, input);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id, @RequestParam int version) { service.delete(id, version); }

    @ExceptionHandler(FloorPlanService.InvalidLayout.class)
    ProblemDetail invalid() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid floor plan geometry or room");
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail stale() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Reload the latest floor plan");
    }
}
