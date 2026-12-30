package com.housekeeper.services;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfEnvironmentVariable(named="HK_ISOLATED_VECTOR_TEST",matches="true")
class VectorBatchTest {
    @Test void reconcileAcrossPagesAndRollback() {
        var ds=new DriverManagerDataSource("jdbc:h2:mem:reconcile;DB_CLOSE_DELAY=-1");
        var mysql=new JdbcTemplate(ds);
        mysql.execute("CREATE TABLE assistant_facts AS SELECT 7 AS owner_id,'custom' AS provider, X AS id,1 AS version,'active' AS state FROM SYSTEM_RANGE(1,300)");
        var store=new PgMemoryStore(mysql,System.getenv("HK_TEST_VECTOR_URL"),System.getenv("HK_TEST_VECTOR_PASSWORD"));
        try {
            var rows=new ArrayList<PgMemoryStore.VectorRow>();
            var keys=new ArrayList<String>();
            for(int i=1;i<=300;i++) {
                int version=i%2;
                rows.add(new PgMemoryStore.VectorRow(i,version,"digest","[1,0]"));
                keys.add("fact-"+i+":"+version+":digest");
            }
            for(int i=0;i<rows.size();i+=24)
                store.putAll(7,"custom",rows.subList(i,Math.min(i+24,rows.size())));
            store.putAll(7,"custom",rows.subList(0,24));
            assertEquals(300,store.existing(7,"custom",keys).size());
            store.reconcile();
            assertEquals(150,store.existing(7,"custom",keys).size());
            var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
            tx.executeWithoutResult(s->{ store.evictFacts(7,List.of(1L)); s.setRollbackOnly(); });
            assertTrue(store.existing(7,"custom",keys).contains("fact-1:1:digest"));
            tx.executeWithoutResult(s->store.evictFacts(7,List.of(1L)));
            assertEquals(149,store.existing(7,"custom",keys).size());
        } finally { store.close(); }
    }
}
