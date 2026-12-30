package com.housekeeper.controller;

import com.housekeeper.services.CurrentAccount;
import com.housekeeper.services.PerformanceMonitor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Access(Access.Level.ADMIN)
public class PerformanceController {
    private final CurrentAccount account;
    private final PerformanceMonitor monitor;

    public PerformanceController(CurrentAccount account,PerformanceMonitor monitor) {
        this.account=account;
        this.monitor=monitor;
    }

    @GetMapping("/api/admin/performance")
    public ResponseEntity<PerformanceMonitor.Snapshot> get() {
        if(!account.administrator()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(monitor.current());
    }
}
