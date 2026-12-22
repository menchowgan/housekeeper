package com.housekeeper.mappers;

import com.housekeeper.dto.FloorPlanInput;
import com.housekeeper.dto.FloorPlanLayoutInput;
import com.housekeeper.model.FloorPlan;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface FloorPlanMapper {
    String FIELDS = "id, name, description, canvas_width, canvas_height, background_color, "
        + "COALESCE(default_flag,0) AS is_default, version";

    @Select("SELECT " + FIELDS + " FROM floor_plans ORDER BY id")
    List<FloorPlan> list();

    @Select("SELECT " + FIELDS + ", background_image FROM floor_plans WHERE id=#{id}")
    FloorPlan get(long id);

    @Select("SELECT id FROM floor_plans WHERE default_flag=1")
    Long defaultId();

    @Select("SELECT id FROM floor_plans ORDER BY id FOR UPDATE")
    List<Long> lockIds();

    @Insert("INSERT INTO floor_plans(name,description) VALUES(#{input.name},#{input.description})")
    @Options(useGeneratedKeys=true, keyProperty="key.id")
    void create(@Param("input") FloorPlanInput input, @Param("key") GeneratedKey key);

    @Update("""
        UPDATE floor_plans SET name=#{input.name}, description=#{input.description}, version=version+1
        WHERE id=#{id} AND version=#{input.version}
        """)
    int update(@Param("id") long id, @Param("input") FloorPlanInput input);

    @Update("UPDATE floor_plans SET default_flag=NULL,version=version+1 WHERE default_flag=1 AND id<>#{id}")
    void unsetOthers(long id);

    @Update("UPDATE floor_plans SET default_flag=1 WHERE id=#{id}")
    void makeDefault(long id);

    @Update("""
        UPDATE floor_plans SET canvas_width=#{p.canvasWidth}, canvas_height=#{p.canvasHeight},
          background_color=#{p.backgroundColor}, background_image=#{p.backgroundImage}, version=version+1
        WHERE id=#{id} AND version=#{p.version}
        """)
    int save(@Param("id") long id, @Param("p") FloorPlanLayoutInput input);

    @Delete("DELETE FROM floor_plans WHERE id=#{id} AND version=#{version}")
    int delete(@Param("id") long id, @Param("version") int version);
}
