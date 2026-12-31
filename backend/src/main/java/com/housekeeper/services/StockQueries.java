package com.housekeeper.services;

import com.housekeeper.mappers.ItemMapper;
import com.housekeeper.model.Item;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly=true)
public class StockQueries {
    private static final ZoneId ZONE=ZoneId.of("Asia/Shanghai");
    private final CurrentAccount account;
    private final ItemMapper mapper;
    private final JdbcTemplate db;
    public StockQueries(CurrentAccount account,ItemMapper mapper,JdbcTemplate db) {
        this.account=account;
        this.mapper=mapper;
        this.db=db;
    }

    public record Page(long records,long quantity,int page,List<Item> rows) {}
    public Page page(int page,int size,Long room,boolean unassigned,Long furniture,
                     Long excludeFurniture,String q,String status,boolean expiry) {
        LocalDate today=LocalDate.now(ZONE);
        var filter=new ItemMapper.Filter(account.familyId(),room,unassigned,furniture,excludeFurniture,
            q.strip(),status,today,today.plusDays(7));
        var counts=mapper.counts(filter);
        int actual=(int)Math.min(page,Math.max(1,(counts.records()+size-1)/size));
        var rows=counts.records()==0?List.<Item>of():mapper.page(filter,expiry,size,(actual-1L)*size);
        return new Page(counts.records(),counts.quantity(),actual,rows);
    }

    public record Overview(long records,long quantity,long soon,long late,Map<Long,Long> rooms,
                           Map<Long,Long> furniture,List<Item> recent,List<Item> due) {}
    public Overview overview() {
        long owner=account.familyId();
        LocalDate today=LocalDate.now(ZONE), until=today.plusDays(7);
        Map<Long,Long> rooms=new HashMap<>(), furniture=new HashMap<>();
        long[] totals=new long[4];
        // One grouped pass. An unassigned item contributes to totals but has no room bucket.
        db.query("""
            SELECT r.room_id,f.furniture_id,COUNT(*),SUM(i.quantity),
            SUM(CASE WHEN i.expires_on BETWEEN ? AND ? THEN i.quantity ELSE 0 END),
            SUM(CASE WHEN i.expires_on < ? THEN i.quantity ELSE 0 END)
            FROM items i LEFT JOIN room_items r ON r.item_id=i.id
            LEFT JOIN furniture_items f ON f.item_id=i.id
            WHERE i.owner_id=? GROUP BY r.room_id,f.furniture_id
            """,r->{
                Long room=r.getObject(1,Long.class), place=r.getObject(2,Long.class);
                if (room!=null) rooms.merge(room,r.getLong(4),Long::sum);
                if (place!=null) furniture.merge(place,r.getLong(4),Long::sum);
                for(int i=0;i<4;i++) totals[i]+=r.getLong(i+3);
            },today,until,today,owner);
        return new Overview(totals[0],totals[1],totals[2],totals[3],rooms,furniture,
            mapper.recent(owner),mapper.due(owner,until));
    }
}
