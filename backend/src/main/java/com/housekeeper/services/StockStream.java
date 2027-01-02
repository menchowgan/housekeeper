package com.housekeeper.services;

import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class StockStream {
    public record Change(long family, boolean locations) {}
    private record Snapshot(long family,String permission,long password,long stock,long locations) {}
    private final NamedParameterJdbcTemplate db;
    private final CurrentAccount account;
    private final Set<Client> clients=ConcurrentHashMap.newKeySet();

    public StockStream(NamedParameterJdbcTemplate db,CurrentAccount account) {
        this.db=db;
        this.account=account;
    }

    // Update in the writer's transaction. Readers on any node see only committed revisions.
    @TransactionalEventListener(phase=TransactionPhase.BEFORE_COMMIT)
    public void change(Change event) {
        String column=event.locations()?"location_revision":"stock_revision";
        db.update("UPDATE families SET "+column+"="+column+"+1 WHERE id=:family",Map.of("family",event.family()));
    }

    public SseEmitter subscribe(HttpSession session) {
        Client c=new Client(session,account.id(),account.familyId(),account.home().role().name(),account.user().passwordVersion());
        c.out.onCompletion(()->clients.remove(c));
        c.out.onTimeout(()->clients.remove(c));
        c.out.onError(error->clients.remove(c));
        clients.add(c);
        return c.out;
    }

    // One membership + revision lookup per group of users, independent of the number of tabs.
    @Scheduled(fixedDelay=1200)
    public void poll() {
        var active=List.copyOf(clients);
        for (int i=0;i<active.size();i+=256) {
            var group=active.subList(i,Math.min(i+256,active.size()));
            var rows=new HashMap<Long,Snapshot>();
            db.query("""
                SELECT m.user_id,m.family_id,m.permission,u.password_version,f.stock_revision,f.location_revision
                FROM family_members m JOIN users u ON u.id=m.user_id JOIN families f ON f.id=m.family_id
                WHERE u.status='ACTIVE' AND m.user_id IN (:users)
                """,Map.of("users",group.stream().map(c->c.user).distinct().toList()),rs->{
                    rows.put(rs.getLong(1),new Snapshot(rs.getLong(2),rs.getString(3),rs.getLong(4),
                        rs.getLong(5),rs.getLong(6)));
                });
            for (Client c:group) c.dispatch(rows.get(c.user));
        }
    }

    private final class Client {
        final SseEmitter out=new SseEmitter(900_000L);
        final AtomicBoolean sending=new AtomicBoolean();
        final HttpSession session;
        final long user,family,password;
        final String permission;
        long stock=-1,locations=-1,last;
        Client(HttpSession session,long user,long family,String permission,long password) {
            this.session=session; this.user=user; this.family=family;
            this.permission=permission; this.password=password;
        }
        boolean valid(Snapshot row) {
            try {
                return row!=null && row.family()==family && row.password()==password
                    && permission.equals(row.permission()) && Objects.equals(session.getAttribute("userId"),user);
            } catch (IllegalStateException expired) { return false; }
        }
        void dispatch(Snapshot row) {
            if (!sending.compareAndSet(false,true)) return;
            boolean valid=valid(row);
            if (valid && stock==row.stock() && locations==row.locations() && System.nanoTime()-last<15_000_000_000L) {
                sending.set(false);
                return;
            }
            Thread.startVirtualThread(()->{
                try {
                    if (!valid) {
                        clients.remove(this);
                        out.send(SseEmitter.event().name("reset").data("session"));
                        out.complete();
                        return;
                    }
                    String kind=locations!=row.locations()?"locations":stock!=row.stock()?"stock":"heartbeat";
                    out.send(SseEmitter.event().name(kind).data("refresh"));
                    stock=row.stock();
                    locations=row.locations();
                    last=System.nanoTime();
                } catch (Exception disconnected) {
                    clients.remove(this);
                    out.completeWithError(disconnected);
                } finally { sending.set(false); }
            });
        }
    }
}
