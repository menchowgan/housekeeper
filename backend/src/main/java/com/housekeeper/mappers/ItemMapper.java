package com.housekeeper.mappers;

import com.housekeeper.dto.ItemInput;
import com.housekeeper.model.Item;
import com.housekeeper.model.Assignment;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ItemMapper {
    String ITEM = """
        SELECT i.id, i.name, i.description, i.image_url, i.quantity, i.expires_on,
               r.room_id, i.created_at, i.updated_at
        FROM items i LEFT JOIN room_items r ON i.id = r.item_id
        """;

    @Select(ITEM + " WHERE i.owner_id=#{owner} AND (#{roomId} IS NULL OR r.room_id=#{roomId}) ORDER BY i.id DESC")
    List<Item> items(@Param("owner") long owner, @Param("roomId") Long roomId);

    @Select(ITEM + " WHERE i.owner_id=#{owner} AND i.id=#{id}")
    Item item(@Param("owner") long owner, @Param("id") long id);

    @Select("SELECT id FROM items WHERE owner_id=#{owner} AND id=#{id} FOR UPDATE")
    Long lockItem(@Param("owner") long owner, @Param("id") long id);

    @Insert("""
        INSERT INTO items(owner_id,name, description, image_url, quantity, expires_on)
        VALUES(#{owner},#{i.name}, #{i.description}, #{i.imageUrl}, #{i.quantity}, #{i.expiresOn})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "key.id")
    void createItem(@Param("owner") long owner, @Param("i") ItemInput item, @Param("key") GeneratedKey key);

    @Update("""
        UPDATE items SET name=#{i.name}, description=#{i.description}, image_url=#{i.imageUrl},
            quantity=#{i.quantity}, expires_on=#{i.expiresOn} WHERE owner_id=#{owner} AND id=#{id}
        """)
    int updateItem(@Param("owner") long owner, @Param("id") long id, @Param("i") ItemInput item);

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
