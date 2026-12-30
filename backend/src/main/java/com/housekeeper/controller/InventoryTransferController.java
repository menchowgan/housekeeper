package com.housekeeper.controller;

import com.housekeeper.services.InventoryTransfer;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@Access(Access.Level.BASIC)
@RequestMapping("/api/inventory")
public class InventoryTransferController {
    private final InventoryTransfer service;

    public InventoryTransferController(InventoryTransfer service) {
        this.service=service;
    }

    @GetMapping("/export")
    InventoryTransfer.Snapshot export(@RequestParam(defaultValue="all") String scope) {
        return service.export(scope);
    }

    @PostMapping("/import")
    InventoryTransfer.Result restore(@RequestBody JsonNode file) {
        return service.restore(file);
    }
}
