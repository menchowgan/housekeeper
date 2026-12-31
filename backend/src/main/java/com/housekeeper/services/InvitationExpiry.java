package com.housekeeper.services;

import java.util.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class InvitationExpiry {
    public record ScheduledInvite(String id,long expiresAt) {}
    static final String KEY="housekeeper:family:invites:expiry:v1";
    private static final int LIMIT=256;
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(InvitationExpiry.class);
    private final StringRedisTemplate redis;
    private final NamedParameterJdbcTemplate db;
    private final boolean enabled;
    private volatile long retryAt;

    public InvitationExpiry(StringRedisTemplate redis,NamedParameterJdbcTemplate db,
            @org.springframework.beans.factory.annotation.Value("${HK_INVITE_REDIS:true}") boolean enabled) {
        this.redis=redis;
        this.db=db;
        this.enabled=enabled;
    }

    private void unavailable() {
        retryAt=System.currentTimeMillis()+30000;
        LOG.warn("Invite queue unavailable. Indexed database cleanup remains active.");
    }

    @TransactionalEventListener
    public void schedule(ScheduledInvite invite) {
        if (!enabled || System.currentTimeMillis()<retryAt) return;
        try {
            redis.opsForZSet().add(KEY,invite.id(),invite.expiresAt());
        } catch (org.springframework.dao.DataAccessException ex) {
            unavailable();
        }
    }

    // Acknowledge only after SQL succeeds. Duplicate delivery and cancelled UUIDs are harmless.
    @Scheduled(fixedDelay=1000, initialDelay=1000)
    public void drain() {
        long now=System.currentTimeMillis();
        if (!enabled || now<retryAt) return;
        Set<String> ids;
        try {
            ids=redis.opsForZSet().rangeByScore(KEY,0,now,0,LIMIT);
        } catch (org.springframework.dao.DataAccessException ex) {
            unavailable();
            return;
        }
        if (ids==null || ids.isEmpty()) return;
        delete(ids,now);
        try {
            redis.opsForZSet().remove(KEY,ids.toArray());
        } catch (org.springframework.dao.DataAccessException ex) {
            unavailable();
        }
    }

    private void delete(Collection<String> ids,long now) {
        db.update("DELETE FROM family_invitations WHERE id IN (:ids) AND expires_at<=:now",
            Map.of("ids",ids,"now",now));
    }

    // Covers pre-upgrade rows, process crashes after commit, and Redis loss.
    @Scheduled(fixedDelay=60000,initialDelay=5000)
    public void reconcile() {
        long now=System.currentTimeMillis();
        var ids=db.queryForList("""
            SELECT id FROM family_invitations WHERE expires_at<=:now
            ORDER BY expires_at,id LIMIT :limit
            """,Map.of("now",now,"limit",LIMIT),String.class);
        if(!ids.isEmpty()) delete(ids,now);
    }
}
