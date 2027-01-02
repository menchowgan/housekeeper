package com.housekeeper.services;

import com.housekeeper.dto.UserInput;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@DependsOnDatabaseInitialization
public class DatabaseUpgrade {
    private final JdbcTemplate db;
    private final UserService users;
    private final String password;

    public DatabaseUpgrade(JdbcTemplate db, UserService users,
                           @Value("${HK_INITIAL_ADMIN_PASSWORD:}") String password) {
        this.db = db;
        this.users = users;
        this.password = password;
    }

    @PostConstruct
    void upgrade() {
        if (!hasColumn("families","stock_revision"))
            db.execute("ALTER TABLE families ADD COLUMN stock_revision BIGINT NOT NULL DEFAULT 0");
        if (!hasColumn("families","location_revision"))
            db.execute("ALTER TABLE families ADD COLUMN location_revision BIGINT NOT NULL DEFAULT 0");
        if (!hasColumn("items","version"))
            db.execute("ALTER TABLE items ADD COLUMN version BIGINT NOT NULL DEFAULT 1");
        db.update("INSERT INTO families(id) SELECT u.id FROM users u LEFT JOIN families f ON f.id=u.id WHERE f.id IS NULL");
        db.update("""
            INSERT INTO family_members(user_id,family_id,permission)
            SELECT u.id,u.id,'OWNER' FROM users u LEFT JOIN family_members m ON m.user_id=u.id WHERE m.user_id IS NULL
            """);
        ensureIndex("family_invitations","idx_invite_expiry","expires_at,id");
        upgradeFacts();
        ensureIndex("assistant_facts","idx_fact_recent","owner_id,provider,state,source_time,id");
        ensureIndex("assistant_facts","idx_fact_subject","owner_id,provider,category,subject,source_time,turn_no,id");
        // Each MySQL ALTER is atomic. Old rows remain unassigned until explicitly claimed.
        upgradeTable("rooms", "DROP INDEX uq_rooms_name, ADD UNIQUE uq_rooms_name(owner_id,name)");
        upgradeTable("items", "DROP INDEX idx_items_expiry, ADD INDEX idx_items_expiry(owner_id,expires_on)");
        upgradeTable("floor_plans", "DROP INDEX uq_plan_default, ADD UNIQUE uq_plan_default(owner_id,default_flag)");
        if (!hasColumn("floor_plan_elements", "furniture_style"))
            db.execute("ALTER TABLE floor_plan_elements ADD COLUMN furniture_style VARCHAR(20)");
        if (!hasColumn("floor_plan_elements", "floor_material"))
            db.execute("ALTER TABLE floor_plan_elements ADD COLUMN floor_material VARCHAR(16)");
        if (!hasColumn("floor_plan_elements", "quarter_turns"))
            db.execute("ALTER TABLE floor_plan_elements ADD COLUMN quarter_turns INT");
        if (!hasColumn("users", "recovery_hash"))
            db.execute("ALTER TABLE users ADD COLUMN recovery_hash VARCHAR(64)");
        if (!hasColumn("users", "recovery_until"))
            db.execute("ALTER TABLE users ADD COLUMN recovery_until BIGINT");
        if (!hasColumn("users", "password_version"))
            db.execute("ALTER TABLE users ADD COLUMN password_version BIGINT NOT NULL DEFAULT 0");
        if (mysql()) {
            if (!hasColumn("users", "username_key"))
                db.execute("ALTER TABLE users ADD COLUMN username_key VARCHAR(64) GENERATED ALWAYS AS (LOWER(username)) STORED");
            ensureUniqueIndex("users", "uq_users_username_key", "username_key");
        }
        if (!password.isBlank() && db.queryForObject(
                "SELECT COUNT(*) FROM users WHERE LOWER(username)='admin'", Integer.class) == 0) {
            users.create(new UserInput("admin", "ACTIVE", "ADMIN", password));
        }
    }

    // Backfill ownership before detaching the old cascading foreign key. Resume after interrupted DDL.
    private void upgradeFacts() {
        if (hasColumn("assistant_facts","is_manual")) return;
        if (!hasColumn("assistant_facts","owner_id"))
            db.execute("ALTER TABLE assistant_facts ADD owner_id BIGINT, ADD provider VARCHAR(32)");
        db.update("""
                UPDATE assistant_facts f JOIN assistant_sessions s ON s.id=f.session_id
                SET f.owner_id=s.owner_id,f.provider=s.provider
                """);
        for (String key : db.queryForList("""
                SELECT CONSTRAINT_NAME FROM information_schema.KEY_COLUMN_USAGE
                WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='assistant_facts'
                AND COLUMN_NAME='session_id' AND REFERENCED_TABLE_NAME='assistant_sessions'
                """,String.class))
            db.execute("ALTER TABLE assistant_facts DROP FOREIGN KEY `"+key.replace("`","``")+"`");
        db.execute("""
                ALTER TABLE assistant_facts MODIFY owner_id BIGINT NOT NULL, MODIFY provider VARCHAR(32) NOT NULL,
                MODIFY session_id CHAR(36) NULL, ADD is_manual BOOLEAN NOT NULL DEFAULT FALSE,
                ADD INDEX idx_fact_owner(owner_id,provider,state),
                ADD FOREIGN KEY(owner_id) REFERENCES users(id) ON DELETE CASCADE,
                ADD FOREIGN KEY(session_id) REFERENCES assistant_sessions(id) ON DELETE SET NULL
                """);
    }

    // Both identifiers and column lists come exclusively from the fixed definitions above.
    private void ensureIndex(String source,String name,String columns) {
        boolean exists=db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>) connection->{
            var metadata=connection.getMetaData();
            String table=metadata.storesUpperCaseIdentifiers()?source.toUpperCase(java.util.Locale.ROOT):source;
            try(var indexes=metadata.getIndexInfo(connection.getCatalog(),null,table,false,true)) {
                while(indexes.next()) if(name.equalsIgnoreCase(indexes.getString("INDEX_NAME"))) return true;
            }
            return false;
        });
        if(!exists) db.execute("CREATE INDEX "+name+" ON "+source+"("+columns+")");
    }

    private void ensureUniqueIndex(String source,String name,String columns) {
        boolean exists=db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>) connection->{
            var metadata=connection.getMetaData();
            String table=metadata.storesUpperCaseIdentifiers()?source.toUpperCase(java.util.Locale.ROOT):source;
            try(var indexes=metadata.getIndexInfo(connection.getCatalog(),null,table,false,true)) {
                while(indexes.next()) if(name.equalsIgnoreCase(indexes.getString("INDEX_NAME"))) return true;
            }
            return false;
        });
        if(!exists) db.execute("CREATE UNIQUE INDEX "+name+" ON "+source+"("+columns+")");
    }

    private void upgradeTable(String table, String indexes) {
        if (!hasColumn(table, "owner_id"))
            db.execute("ALTER TABLE " + table + " ADD COLUMN owner_id BIGINT, " + indexes);
    }

    private boolean mysql() {
        return Boolean.TRUE.equals(db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>) connection ->
                connection.getMetaData().getDatabaseProductName().toLowerCase(java.util.Locale.ROOT).contains("mysql")));
    }

    private boolean hasColumn(String table, String column) {
        return db.query("SELECT * FROM " + table + " WHERE 1=0", rs -> {
            var meta = rs.getMetaData();
            for (int i=1; i<=meta.getColumnCount(); i++)
                if (column.equalsIgnoreCase(meta.getColumnName(i))) return true;
            return false;
        });
    }
}
