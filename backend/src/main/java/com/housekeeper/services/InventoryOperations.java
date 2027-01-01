package com.housekeeper.services;

import java.util.UUID;
import java.util.function.Supplier;
import java.util.HexFormat;
import java.security.MessageDigest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
public class InventoryOperations {
    private final CurrentAccount account;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public InventoryOperations(CurrentAccount account,JdbcTemplate db,ObjectMapper json) {
        this.account=account;
        this.db=db;
        this.json=json;
    }

    // Claim and result commit with the inventory mutation. A competing insert waits for commit or rollback.
    @Transactional
    public Object once(UUID key,String action,Object input,Supplier<?> execute) {
        if (key==null) return execute.get();
        long family=account.familyId(), actor=account.id();
        String fingerprint;
        try {
            fingerprint=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(json.writeValueAsBytes(java.util.List.of(action,input))));
        } catch(java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
        try {
            db.update("INSERT INTO inventory_operations(family_id,actor_id,operation_id,fingerprint) VALUES(?,?,?,?)",
                    family,actor,key.toString(),fingerprint);
        } catch(DuplicateKeyException duplicate) {
            return db.queryForObject("""
                    SELECT fingerprint,result_json FROM inventory_operations
                    WHERE family_id=? AND actor_id=? AND operation_id=? FOR UPDATE
                    """,(rs,n)->{
                if (!fingerprint.equals(rs.getString(1)))
                    throw new ResponseStatusException(HttpStatus.CONFLICT,"Operation changed");
                return json.readTree(rs.getString(2));
            },family,actor,key.toString());
        }
        Object result=execute.get();
        db.update("UPDATE inventory_operations SET result_json=? WHERE family_id=? AND actor_id=? AND operation_id=?",
                json.writeValueAsString(result),family,actor,key.toString());
        return result;
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=3600000,initialDelay=3600000)
    public void expire() {
        db.update("DELETE FROM inventory_operations WHERE created_at<? LIMIT 2000",
                java.sql.Timestamp.from(java.time.Instant.now().minus(java.time.Duration.ofDays(7))));
    }
}
