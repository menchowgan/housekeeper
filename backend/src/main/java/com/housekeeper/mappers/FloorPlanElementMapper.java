package com.housekeeper.mappers;

import com.housekeeper.model.FloorPlanElement;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface FloorPlanElementMapper {
    @Select("""
        SELECT room_id, element_type, x, y, width, height, fill_color, border_color, label, points
        FROM floor_plan_elements WHERE floor_plan_id=#{id} ORDER BY z_index
        """)
    List<FloorPlanElement> list(long id);

    @Delete("DELETE FROM floor_plan_elements WHERE floor_plan_id=#{id}")
    void clear(long id);

    @Insert("""
        <script>
        INSERT INTO floor_plan_elements
          (floor_plan_id,room_id,element_type,x,y,width,height,fill_color,border_color,label,points,z_index)
        VALUES
        <foreach collection="elements" item="e" index="i" separator=",">
          (#{id},#{e.roomId},#{e.elementType},#{e.x},#{e.y},#{e.width},#{e.height},
           #{e.fillColor},#{e.borderColor},#{e.label},#{e.points},#{i})
        </foreach>
        </script>
        """)
    void insert(@Param("id") long id, @Param("elements") List<FloorPlanElement> elements);
}
