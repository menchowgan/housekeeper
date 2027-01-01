package com.housekeeper.services;

import com.housekeeper.mappers.FloorPlanMapper;
import com.housekeeper.model.FloorPlan;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

// HTTP reads only. Never publish an uncommitted layout from save/import transactions.
@Service
public class FloorPlanCache {
    private final CurrentAccount account;
    private final FloorPlanMapper plans;
    private final FloorPlanService source;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final boolean enabled;
    private volatile long retryAt;

    public FloorPlanCache(CurrentAccount account, FloorPlanMapper plans, FloorPlanService source,
            StringRedisTemplate redis, ObjectMapper json, @Value("${HK_PLAN_CACHE:true}") boolean enabled) {
        this.account=account;
        this.plans=plans;
        this.source=source;
        this.redis=redis;
        this.json=json;
        this.enabled=enabled;
    }

    private FloorPlan load(Long id) {
        return id==null ? source.current() : source.get(id);
    }

    public FloorPlan read(Long id) {
        if (!enabled || System.currentTimeMillis()<retryAt) return load(id);
        long family=account.familyId();
        FloorPlan stamp=plans.stamp(family,id);
        if (stamp==null) {
            if (id==null) return null;
            throw new ResourceNotFoundException();
        }
        String key="housekeeper:plan:v1:"+family+":"+stamp.id+":"+stamp.version+":"+stamp.isDefault;
        try {
            String raw=redis.opsForValue().get(key);
            if (raw!=null) {
                FloorPlan cached=json.readValue(raw,FloorPlan.class);
                if (cached!=null && cached.elements!=null && matches(cached,stamp)) return cached;
            }
        } catch (org.springframework.dao.DataAccessException e) {
            unavailable();
            return load(id);
        } catch (tools.jackson.core.JacksonException ignored) {
            // Replace unreadable entries from SQL.
        }
        FloorPlan plan=load(id);
        // A concurrent save or default switch can occur between stamp and load.
        if (plan!=null && matches(plan,stamp)) {
            try {
                String raw=json.writeValueAsString(plan);
                if (raw.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=524288)
                    redis.opsForValue().set(key,raw,Duration.ofMinutes(15));
            } catch (org.springframework.dao.DataAccessException | tools.jackson.core.JacksonException e) {
                unavailable();
            }
        }
        return plan;
    }

    private static boolean matches(FloorPlan p,FloorPlan stamp) {
        return p.id==stamp.id && p.version==stamp.version && p.isDefault==stamp.isDefault;
    }

    private void unavailable() {
        retryAt=System.currentTimeMillis()+30000;
        org.slf4j.LoggerFactory.getLogger(FloorPlanCache.class).warn("Plan cache unavailable, using SQL for 30s");
    }
}
