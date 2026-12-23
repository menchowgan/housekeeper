package com.housekeeper.mappers;

import com.housekeeper.model.FloorPlanElement;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface FloorPlanElementMapper {
    @Select("""
        SELECT room_id, element_type, x, y, width, height, fill_color, border_color, label, points,
               CASE WHEN element_type='FURNITURE' THEN id END AS furniture_id, furniture_style, quarter_turns
        FROM floor_plan_elements WHERE floor_plan_id=#{id} ORDER BY z_index
        """)
    List<FloorPlanElement> list(long id);

    @Select("""
        SELECT p.id FROM floor_plan_elements e JOIN floor_plans p ON p.id=e.floor_plan_id
        WHERE p.owner_id=#{owner} AND e.id=#{id} AND e.element_type='FURNITURE' FOR UPDATE
        """)
    Long lockPlan(@Param("owner") long owner, @Param("id") long id);

    @Delete("""
        <script>
        DELETE FROM floor_plan_elements WHERE floor_plan_id=#{id}
        <if test="!retained.isEmpty()">
          AND id NOT IN
          <foreach collection="retained" item="key" open="(" separator="," close=")">#{key}</foreach>
        </if>
        </script>
        """)
    void clearExcept(@Param("id") long id, @Param("retained") java.util.Set<Long> retained);

    @Update("""
        UPDATE floor_plan_elements SET x=#{e.x}, y=#{e.y}, width=#{e.width}, height=#{e.height},
          fill_color=#{e.fillColor}, border_color=#{e.borderColor}, label=#{e.label}, z_index=#{z},
          furniture_style=#{e.furnitureStyle}, quarter_turns=#{e.quarterTurns}
        WHERE id=#{e.furnitureId} AND floor_plan_id=#{id} AND element_type='FURNITURE'
        """)
    void updateFurniture(@Param("id") long id, @Param("e") FloorPlanElement element, @Param("z") int z);

    record Placement(FloorPlanElement shape, int z) {}

    @Insert("""
        <script>
        INSERT INTO floor_plan_elements
          (floor_plan_id,room_id,element_type,x,y,width,height,fill_color,border_color,label,points,z_index,furniture_style,quarter_turns)
        VALUES
        <foreach collection="elements" item="placement" separator=",">
          (#{id},#{placement.shape.roomId},#{placement.shape.elementType},#{placement.shape.x},#{placement.shape.y},#{placement.shape.width},#{placement.shape.height},
           #{placement.shape.fillColor},#{placement.shape.borderColor},#{placement.shape.label},#{placement.shape.points},#{placement.z},
           #{placement.shape.furnitureStyle},#{placement.shape.quarterTurns})
        </foreach>
        </script>
        """)
    void insert(@Param("id") long id, @Param("elements") List<Placement> elements);
}
