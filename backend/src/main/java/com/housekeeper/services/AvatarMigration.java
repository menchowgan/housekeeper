package com.housekeeper.services;

import java.util.ArrayList;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class AvatarMigration implements ApplicationRunner {
    private final AvatarStorage storage;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;

    public AvatarMigration(AvatarStorage storage,JdbcTemplate db,TransactionTemplate tx) {
        this.storage=storage;
        this.db=db;
        this.tx=tx;
    }

    @Override public void run(ApplicationArguments args) {
        while(Boolean.TRUE.equals(tx.execute(status->migrateBatch()))) {
            // Only legacy data URLs are selected. Completed batches survive a restart.
        }
    }

    private boolean migrateBatch() {
        record Legacy(long owner,String avatar) {}
        var rows=db.query("""
                SELECT user_id,avatar FROM user_profiles WHERE avatar LIKE 'data:%'
                ORDER BY user_id LIMIT 32 FOR UPDATE
                """,(rs,n)->new Legacy(rs.getLong(1),rs.getString(2)));
        if(rows.isEmpty()) return false;
        var batch=new ArrayList<Object[]>();
        for(var row:rows) {
            String key=storage.create(AvatarStorage.legacy(row.avatar()));
            batch.add(new Object[]{key,row.owner()});
        }
        db.batchUpdate("UPDATE user_profiles SET avatar=?,version=version+1 WHERE user_id=?",batch);
        return rows.size()==32;
    }
}
