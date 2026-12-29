package com.housekeeper.mappers;

import com.housekeeper.dto.RoomInput;
import com.housekeeper.model.Room;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface RoomMapper {
    String ROOM = "SELECT id, name, description, image_url, created_at, updated_at FROM rooms";

    @Select(ROOM + " WHERE owner_id=#{owner} ORDER BY id DESC")
    List<Room> rooms(@Param("owner") long owner);

    @Select(ROOM + " WHERE owner_id=#{owner} AND id=#{id}")
    Room room(@Param("owner") long owner, @Param("id") long id);

    @Insert("INSERT INTO rooms(owner_id,name, description, image_url) VALUES(#{owner},#{r.name}, #{r.description}, #{r.imageUrl})")
    @Options(useGeneratedKeys = true, keyProperty = "key.id")
    void createRoom(@Param("owner") long owner, @Param("r") RoomInput room, @Param("key") GeneratedKey key);

    @Insert("""
        <script>
        INSERT INTO rooms(owner_id,name,description,image_url) VALUES
        <foreach collection="rows" item="r" separator=",">
        (#{owner},#{r.name},#{r.description},#{r.imageUrl})
        </foreach>
        </script>
        """)
    void insertBatch(@Param("owner") long owner,@Param("rows") List<RoomInput> rows);

    @Update("UPDATE rooms SET name=#{r.name}, description=#{r.description}, image_url=#{r.imageUrl} WHERE owner_id=#{owner} AND id=#{id}")
    int updateRoom(@Param("owner") long owner, @Param("id") long id, @Param("r") RoomInput room);

    @Delete("""
        <script>
        DELETE FROM rooms WHERE owner_id=#{owner} AND id IN
        <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
        </script>
        """)
    int deleteMany(@Param("owner") long owner, @Param("ids") java.util.Set<Long> ids);

    @Delete("DELETE FROM rooms WHERE owner_id=#{owner} AND id=#{id}")
    int deleteRoom(@Param("owner") long owner, @Param("id") long id);
}
