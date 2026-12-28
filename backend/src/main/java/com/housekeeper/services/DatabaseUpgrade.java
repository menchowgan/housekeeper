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
        // Each MySQL ALTER is atomic. Old rows remain unassigned until explicitly claimed.
        upgradeTable("rooms", "DROP INDEX uq_rooms_name, ADD UNIQUE uq_rooms_name(owner_id,name)");
        upgradeTable("items", "DROP INDEX idx_items_expiry, ADD INDEX idx_items_expiry(owner_id,expires_on)");
        upgradeTable("floor_plans", "DROP INDEX uq_plan_default, ADD UNIQUE uq_plan_default(owner_id,default_flag)");
        if (!hasColumn("floor_plan_elements", "furniture_style"))
            db.execute("ALTER TABLE floor_plan_elements ADD COLUMN furniture_style VARCHAR(20)");
        if (!hasColumn("floor_plan_elements", "quarter_turns"))
            db.execute("ALTER TABLE floor_plan_elements ADD COLUMN quarter_turns INT");
        if (!hasColumn("users", "recovery_hash"))
            db.execute("ALTER TABLE users ADD COLUMN recovery_hash VARCHAR(64)");
        if (!hasColumn("users", "recovery_until"))
            db.execute("ALTER TABLE users ADD COLUMN recovery_until BIGINT");
        if (!hasColumn("users", "password_version"))
            db.execute("ALTER TABLE users ADD COLUMN password_version BIGINT NOT NULL DEFAULT 0");
        if (!password.isBlank() && db.queryForObject(
                "SELECT COUNT(*) FROM users WHERE LOWER(username)='admin'", Integer.class) == 0) {
            users.create(new UserInput("admin", "ACTIVE", "ADMIN", password));
        }
    }

    private void upgradeTable(String table, String indexes) {
        if (!hasColumn(table, "owner_id"))
            db.execute("ALTER TABLE " + table + " ADD COLUMN owner_id BIGINT, " + indexes);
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
