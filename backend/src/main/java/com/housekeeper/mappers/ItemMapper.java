package com.housekeeper.mappers;

import com.housekeeper.dto.ItemInput;
import com.housekeeper.model.Item;
import com.housekeeper.model.Assignment;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ItemMapper {
    String FIELDS = """
        SELECT i.id, i.name, i.description, i.image_url, i.quantity, i.expires_on,
               r.room_id, f.furniture_id, e.label AS furniture_name, i.created_at, i.updated_at, i.version
        """;
    String ITEM_FROM = """
        FROM items i LEFT JOIN room_items r ON i.id = r.item_id
        LEFT JOIN furniture_items f ON f.item_id=i.id
        LEFT JOIN floor_plan_elements e ON e.id=f.furniture_id
        """;

    String ITEM = FIELDS + ITEM_FROM;
    record Filter(long owner,Long room,boolean unassigned,Long furniture,Long excludeFurniture,
                  String q,String status,java.time.LocalDate today,java.time.LocalDate until) {}
    String FILTER = """
        WHERE i.owner_id=#{filter.owner}
        <if test="filter.unassigned">AND r.room_id IS NULL</if>
        <if test="filter.room!=null">AND r.room_id=#{filter.room}</if>
        <if test="filter.furniture!=null">AND f.furniture_id=#{filter.furniture}</if>
        <if test="filter.excludeFurniture!=null">
          AND (f.furniture_id IS NULL OR f.furniture_id!=#{filter.excludeFurniture})
        </if>
        <if test="filter.q.length()>0">
          AND (LOCATE(LOWER(#{filter.q}),LOWER(i.name))>0 OR LOCATE(LOWER(#{filter.q}),LOWER(e.label))>0)
        </if>
        <choose>
          <when test="filter.status=='soon'">AND i.expires_on BETWEEN #{filter.today} AND #{filter.until}</when>
          <when test="filter.status=='late'">AND i.expires_on &lt; #{filter.today}</when>
          <when test="filter.status=='due'">AND i.expires_on &lt;= #{filter.until}</when>
        </choose>
        """;

    record Counts(long records,long quantity) {}
    @Select("""
        <script>SELECT COUNT(*), COALESCE(SUM(i.quantity),0) FROM items i
        <if test="filter.unassigned or filter.room!=null">
          LEFT JOIN room_items r ON i.id=r.item_id
        </if>
        <if test="filter.furniture!=null or filter.excludeFurniture!=null or filter.q.length()>0">
          LEFT JOIN furniture_items f ON f.item_id=i.id
        </if>
        <if test="filter.q.length()>0">
          LEFT JOIN floor_plan_elements e ON e.id=f.furniture_id
        </if>
        """+FILTER+"</script>")
    Counts counts(@Param("filter") Filter filter);

    @Select("<script>"+ITEM+FILTER+"""
        ORDER BY <if test="expiry">i.expires_on,</if> i.id DESC LIMIT #{size} OFFSET #{offset}
        </script>
        """)
    List<Item> page(@Param("filter") Filter filter,@Param("expiry") boolean expiry,
        @Param("size") int size,@Param("offset") long offset);

    @Select(ITEM+" WHERE i.owner_id=#{owner} ORDER BY i.id DESC LIMIT 4")
    List<Item> recent(@Param("owner") long owner);

    @Select(ITEM+" WHERE i.owner_id=#{owner} AND i.expires_on<=#{until} ORDER BY i.expires_on,i.id LIMIT 5")
    List<Item> due(@Param("owner") long owner,@Param("until") java.time.LocalDate until);

    final class BatchRow {
        public Long id;
        public final ItemInput item;
        public BatchRow(ItemInput item) { this.item=item; }
    }

    @Select("""
        <script>
        SELECT id FROM rooms WHERE owner_id=#{owner} AND id IN
        <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
        ORDER BY id FOR UPDATE
        </script>
        """)
    List<Long> lockRooms(@Param("owner") long owner,@Param("ids") java.util.Set<Long> ids);

    @Insert("""
        <script>
        INSERT INTO items(owner_id,name,description,image_url,quantity,expires_on) VALUES
        <foreach collection="rows" item="r" separator=",">
        (#{owner},#{r.item.name},#{r.item.description},#{r.item.imageUrl},#{r.item.quantity},#{r.item.expiresOn})
        </foreach>
        </script>
        """)
    @Options(useGeneratedKeys=true,keyProperty="rows.id",keyColumn="id")
    void insertBatch(@Param("owner") long owner,@Param("rows") List<BatchRow> rows);

    @Insert("""
        <script>
        INSERT INTO room_items(item_id,room_id) VALUES
        <foreach collection="rows" item="r" separator=",">(#{r.id},#{r.item.roomId})</foreach>
        </script>
        """)
    void bindRooms(@Param("rows") List<BatchRow> rows);

    @Insert("""
        <script>
        INSERT INTO furniture_items(item_id,furniture_id) VALUES
        <foreach collection="rows" item="r" separator=",">(#{r.id},#{r.item.furnitureId})</foreach>
        </script>
        """)
    void bindFurniture(@Param("rows") List<BatchRow> rows);

    default void insertLocated(long owner,List<BatchRow> rows) {
        insertBatch(owner,rows);
        if(rows.stream().anyMatch(row->row.id==null)) throw new IllegalStateException("Missing item keys");
        var located=rows.stream().filter(r->r.item.roomId()!=null).toList();
        var stored=rows.stream().filter(r->r.item.furnitureId()!=null).toList();
        if(!located.isEmpty()) bindRooms(located);
        if(!stored.isEmpty()) bindFurniture(stored);
    }

    @Select("<script>"+ITEM+"""
        WHERE i.owner_id=#{owner} AND i.id IN
        <foreach collection="rows" item="r" open="(" separator="," close=")">#{r.id}</foreach>
        ORDER BY i.id
        </script>
        """)
    List<Item> inserted(@Param("owner") long owner,@Param("rows") List<BatchRow> rows);

    @Select(ITEM + " WHERE i.owner_id=#{owner} AND (#{roomId} IS NULL OR r.room_id=#{roomId}) "
            + "AND (#{furnitureId} IS NULL OR f.furniture_id=#{furnitureId}) ORDER BY i.id DESC")
    List<Item> items(@Param("owner") long owner, @Param("roomId") Long roomId,
                     @Param("furnitureId") Long furnitureId);

    @Insert("INSERT INTO furniture_items(item_id, furniture_id) VALUES(#{item}, #{furniture})")
    void storeIn(@Param("item") long item, @Param("furniture") long furniture);

    @Update("UPDATE items SET version=version+1 WHERE owner_id=#{owner} AND id=#{id}")
    void bump(@Param("owner") long owner,@Param("id") long id);

    @Update("UPDATE items SET quantity=quantity+#{delta},version=version+1 WHERE owner_id=#{owner} AND id=#{id} AND quantity+#{delta} BETWEEN 1 AND 2147483647")
    int increment(@Param("owner") long owner,@Param("id") long id,@Param("delta") long delta);

    @Delete("DELETE FROM furniture_items WHERE item_id=#{id}")
    void releaseItem(long id);

    String FURNITURE_IDS = "<foreach collection='ids' item='key' open='(' separator=',' close=')'>#{key}</foreach>";

    @Update("<script>UPDATE items SET version=version+1 WHERE owner_id=#{owner} AND id IN (SELECT item_id FROM furniture_items WHERE furniture_id IN "+FURNITURE_IDS+")</script>")
    void bumpFurniture(@Param("owner") long owner,@Param("ids") java.util.Set<Long> ids);

    @Update("<script>UPDATE items SET version=version+1 WHERE owner_id=#{owner} AND id IN (SELECT item_id FROM room_items WHERE room_id IN "+FURNITURE_IDS+")</script>")
    void bumpRooms(@Param("owner") long owner,@Param("ids") java.util.Set<Long> ids);

    @Update("UPDATE items SET version=version+1 WHERE owner_id=#{owner} AND id IN (SELECT f.item_id FROM furniture_items f JOIN floor_plan_elements e ON e.id=f.furniture_id WHERE e.floor_plan_id=#{plan})")
    void bumpPlan(@Param("owner") long owner,@Param("plan") long plan);

    @Delete("<script>DELETE FROM furniture_items WHERE furniture_id IN "+FURNITURE_IDS+"</script>")
    void emptyFurniture(@Param("ids") java.util.Set<Long> ids);

    @Delete("<script>DELETE FROM room_items WHERE item_id IN (SELECT item_id FROM furniture_items WHERE furniture_id IN "
            +FURNITURE_IDS+")</script>")
    void clearFurnitureRoom(@Param("ids") java.util.Set<Long> ids);

    @Insert("""
        <script>
        INSERT INTO room_items(item_id,room_id)
        SELECT item_id,CASE furniture_id
        <foreach collection="rooms" index="key" item="room">WHEN #{key} THEN #{room}</foreach>
        END FROM furniture_items WHERE furniture_id IN
        <foreach collection="rooms" index="key" item="room" open="(" separator="," close=")">#{key}</foreach>
        </script>
        """)
    void setFurnitureRoom(@Param("rooms") java.util.Map<Long,Long> rooms);

    @Select(ITEM + " WHERE i.owner_id=#{owner} AND i.id=#{id}")
    Item item(@Param("owner") long owner, @Param("id") long id);

    @Select("SELECT version FROM items WHERE owner_id=#{owner} AND id=#{id} FOR UPDATE")
    Long lockItem(@Param("owner") long owner, @Param("id") long id);

    @Insert("""
        INSERT INTO items(owner_id,name, description, image_url, quantity, expires_on)
        VALUES(#{owner},#{i.name}, #{i.description}, #{i.imageUrl}, #{i.quantity}, #{i.expiresOn})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "key.id")
    void createItem(@Param("owner") long owner, @Param("i") ItemInput item, @Param("key") GeneratedKey key);

    @Update("""
        UPDATE items SET version=version+1, name=#{i.name}, description=#{i.description}, image_url=#{i.imageUrl},
            quantity=#{i.quantity}, expires_on=#{i.expiresOn} WHERE owner_id=#{owner} AND id=#{id}
        """)
    int updateItem(@Param("owner") long owner, @Param("id") long id, @Param("i") ItemInput item);

    @Delete("""
        <script>
        DELETE FROM items WHERE owner_id=#{owner} AND id IN
        <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
        </script>
        """)
    int deleteMany(@Param("owner") long owner, @Param("ids") java.util.Set<Long> ids);

    @Delete("DELETE FROM items WHERE owner_id=#{owner} AND id=#{id}")
    int deleteItem(@Param("owner") long owner, @Param("id") long id);

    @Select("SELECT item_id, room_id, created_at, updated_at FROM room_items WHERE item_id=#{id}")
    Assignment assignment(long id);

    @Insert("INSERT INTO room_items(item_id, room_id) VALUES(#{item}, #{room})")
    void assign(@Param("item") long item, @Param("room") long room);

    @Update("UPDATE room_items SET room_id=#{room} WHERE item_id=#{item}")
    void move(@Param("item") long item, @Param("room") long room);

    @Delete("DELETE FROM room_items WHERE item_id=#{id}")
    int unassign(long id);
}
