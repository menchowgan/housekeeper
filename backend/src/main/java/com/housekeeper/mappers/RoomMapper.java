package com.housekeeper.mappers;

import com.housekeeper.dto.RoomInput;
import com.housekeeper.model.Room;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface RoomMapper {
    String ROOM = "SELECT id, name, description, image_url, created_at, updated_at FROM rooms";

    @Select(ROOM + " ORDER BY id DESC")
    List<Room> rooms();

    @Select(ROOM + " WHERE id=#{id}")
    Room room(long id);

    @Insert("INSERT INTO rooms(name, description, image_url) VALUES(#{r.name}, #{r.description}, #{r.imageUrl})")
    @Options(useGeneratedKeys = true, keyProperty = "key.id")
    void createRoom(@Param("r") RoomInput room, @Param("key") GeneratedKey key);

    @Update("UPDATE rooms SET name=#{r.name}, description=#{r.description}, image_url=#{r.imageUrl} WHERE id=#{id}")
    int updateRoom(@Param("id") long id, @Param("r") RoomInput room);

    @Delete("DELETE FROM rooms WHERE id=#{id}")
    int deleteRoom(long id);
}
