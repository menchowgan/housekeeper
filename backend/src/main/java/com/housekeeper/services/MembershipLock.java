package com.housekeeper.services;

import javax.sql.DataSource;
import org.springframework.stereotype.Component;

@Component
public class MembershipLock {
    private final String clause;
    public MembershipLock(DataSource source) throws java.sql.SQLException {
        // Concurrent inventory writers may share the permission row. Revocation must wait.
        try (var c=source.getConnection()) {
            clause="MySQL".equals(c.getMetaData().getDatabaseProductName()) ? " FOR SHARE" : " FOR UPDATE";
        }
    }
    String clause() { return clause; }
}
