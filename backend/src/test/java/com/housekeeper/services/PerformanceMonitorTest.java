package com.housekeeper.services;

import static org.junit.jupiter.api.Assertions.*;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class PerformanceMonitorTest {
    @Test void aggregateAndBound() {
        var registry=new SimpleMeterRegistry();
        try {
            var vectors=new PgMemoryStore(new JdbcTemplate(),"","");
            try {
                var monitor=new PerformanceMonitor(registry,null,vectors);
                for(var uri:new String[]{"/api/admin/performance","/api/health/liveness","UNKNOWN","/api/items/{id}"})
                    registry.timer("http.server.requests","method","GET","uri",uri,"status","200")
                            .record(20,TimeUnit.MILLISECONDS);
                registry.timer("http.server.requests","method","GET","uri","/api/items/{id}","status","500")
                        .record(80,TimeUnit.MILLISECONDS);
                monitor.sample();
                var data=monitor.current();
                assertEquals(2,data.requests());
                assertEquals(1,data.errors());
                assertEquals(50.0,data.averageMs(),0.001);
                assertEquals(1,data.slowest().size());
                assertEquals("GET /api/items/{id}",data.slowest().getFirst().route());
                assertNull(data.vector());
                for(int i=0;i<96;i++) monitor.sample();
                assertEquals(91,monitor.current().history().size());
                assertEquals(0,monitor.current().history().getLast().rps());
                assertNull(monitor.current().history().getLast().latency());
            } finally { vectors.close(); }
        } finally { registry.close(); }
    }
}
