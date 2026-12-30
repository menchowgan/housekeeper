package com.housekeeper.services;

import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.MeterRegistry;
import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class PerformanceMonitor {
    public record Pool(int active,int idle,int waiting,int max) {}
    public record Sample(long time,Double cpu,double heap,double rps,Double latency) {}
    public record Endpoint(String route,long count,long errors,double averageMs) {}
    public record Snapshot(long uptime,long heapUsed,long heapMax,int threads,long gcMs,
                           Pool mysql,Pool vector,long requests,long errors,Double averageMs,
                           List<Sample> history,List<Endpoint> slowest) {}
    private static final class Totals {
        long count,errors;
        double ms;
        Double average() { return count==0?null:ms/count; }
    }

    private final MeterRegistry registry;
    private final DataSource dataSource;
    private final PgMemoryStore vectors;
    private final Deque<Sample> history=new ArrayDeque<>();
    private long previousNanos=System.nanoTime(),previousCount;
    private double previousMs;
    private volatile Snapshot snapshot;

    public PerformanceMonitor(MeterRegistry registry,DataSource dataSource,PgMemoryStore vectors) {
        this.registry=registry;
        this.dataSource=dataSource;
        this.vectors=vectors;
    }

    static Pool pool(HikariDataSource source) {
        var bean=source.getHikariPoolMXBean();
        if(bean==null) return null;
        return new Pool(bean.getActiveConnections(),bean.getIdleConnections(),
                bean.getThreadsAwaitingConnection(),source.getMaximumPoolSize());
    }

    public Snapshot current() {
        if(snapshot==null) synchronized(this) {
            if(snapshot==null) sample();
        }
        return snapshot;
    }

    // Read only framework-generated URI templates. Never use the raw request URL.
    @Scheduled(fixedDelay=10000)
    synchronized void sample() {
        var routes=new HashMap<String,Totals>();
        var all=new Totals();
        for(var timer:registry.find("http.server.requests").timers()) {
            var id=timer.getId();
            String uri=id.getTag("uri");
            if(uri==null || !uri.startsWith("/api/") || uri.startsWith("/api/health")
                    || uri.equals("/api/admin/performance")) continue;
            String status=id.getTag("status");
            long count=timer.count();
            if(count==0) continue;
            double ms=timer.totalTime(TimeUnit.MILLISECONDS);
            var row=routes.computeIfAbsent(id.getTag("method")+" "+uri,k->new Totals());
            row.count+=count;
            all.count+=count;
            row.ms+=ms;
            all.ms+=ms;
            if(status!=null && status.startsWith("5")) {
                row.errors+=count;
                all.errors+=count;
            }
        }
        var slowest=routes.entrySet().stream().map(e->new Endpoint(e.getKey(),e.getValue().count,
                e.getValue().errors,e.getValue().average()))
                .sorted(Comparator.comparingDouble(Endpoint::averageMs).reversed().thenComparing(Endpoint::route))
                .limit(8).toList();
        var heap=ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        long max=heap.getMax()>0?heap.getMax():Runtime.getRuntime().maxMemory();
        long gc=ManagementFactory.getGarbageCollectorMXBeans().stream()
                .mapToLong(b->Math.max(0,b.getCollectionTime())).sum();
        var os=ManagementFactory.getOperatingSystemMXBean();
        double cpu=os instanceof com.sun.management.OperatingSystemMXBean bean?bean.getProcessCpuLoad():-1;
        long now=System.currentTimeMillis(), nanos=System.nanoTime();
        long delta=Math.max(0,all.count-previousCount);
        double seconds=Math.max(0.001,(nanos-previousNanos)/1e9);
        history.addLast(new Sample(now,cpu>=0?cpu*100:null,100.0*heap.getUsed()/max,
                delta/seconds,delta==0?null:Math.max(0,all.ms-previousMs)/delta));
        previousCount=all.count;
        previousMs=all.ms;
        previousNanos=nanos;
        while(history.size()>91 || history.getFirst().time()<now-900000) history.removeFirst();
        snapshot=new Snapshot(ManagementFactory.getRuntimeMXBean().getUptime(),heap.getUsed(),max,
                ManagementFactory.getThreadMXBean().getThreadCount(),gc,
                dataSource instanceof HikariDataSource ds?pool(ds):null,vectors.poolStatus(),
                all.count,all.errors,all.average(),List.copyOf(history),slowest);
    }
}
