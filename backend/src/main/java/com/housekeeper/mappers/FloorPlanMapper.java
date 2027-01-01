package com.housekeeper.mappers;

import com.housekeeper.dto.FloorPlanInput;
import com.housekeeper.dto.FloorPlanLayoutInput;
import com.housekeeper.model.FloorPlan;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface FloorPlanMapper {
    @Select("""
        <script>
        SELECT id,version,COALESCE(default_flag,0) AS is_default FROM floor_plans
        WHERE owner_id=#{owner}
        <choose><when test="id != null">AND id=#{id}</when>
        <otherwise>AND default_flag=1</otherwise></choose>
        </script>
        """)
    FloorPlan stamp(@Param("owner") long owner,@Param("id") Long id);

    String FIELDS = "id, name, description, canvas_width, canvas_height, background_color, "
        + "COALESCE(default_flag,0) AS is_default, version";

    @Select("SELECT " + FIELDS + " FROM floor_plans WHERE owner_id=#{owner} ORDER BY id")
    List<FloorPlan> list(@Param("owner") long owner);

    @Select("<script>SELECT "+FIELDS+"""
        ,background_image FROM floor_plans WHERE owner_id=#{owner}
        <if test="names != null"> AND name IN
          <foreach collection="names" item="name" open="(" separator="," close=")">#{name}</foreach>
        </if>
        ORDER BY id
        </script>
        """)
    List<FloorPlan> layouts(@Param("owner") long owner,@Param("names") java.util.Set<String> names);

    @Select("SELECT " + FIELDS + ", background_image FROM floor_plans WHERE owner_id=#{owner} AND id=#{id}")
    FloorPlan get(@Param("owner") long owner, @Param("id") long id);

    @Select("SELECT id FROM floor_plans WHERE owner_id=#{owner} AND default_flag=1")
    Long defaultId(@Param("owner") long owner);

    @Select("SELECT id FROM floor_plans WHERE owner_id=#{owner} ORDER BY id FOR UPDATE")
    List<Long> lockIds(@Param("owner") long owner);

    @Insert("INSERT INTO floor_plans(owner_id,name,description) VALUES(#{owner},#{input.name},#{input.description})")
    @Options(useGeneratedKeys=true, keyProperty="key.id")
    void create(@Param("owner") long owner, @Param("input") FloorPlanInput input, @Param("key") GeneratedKey key);

    @Update("""
        UPDATE floor_plans SET name=#{input.name}, description=#{input.description}, version=version+1
        WHERE owner_id=#{owner} AND id=#{id} AND version=#{input.version}
        """)
    int update(@Param("owner") long owner, @Param("id") long id, @Param("input") FloorPlanInput input);

    @Update("UPDATE floor_plans SET default_flag=NULL,version=version+1 WHERE owner_id=#{owner} AND default_flag=1 AND id<>#{id}")
    void unsetOthers(@Param("owner") long owner, @Param("id") long id);

    @Update("UPDATE floor_plans SET default_flag=1 WHERE owner_id=#{owner} AND id=#{id}")
    void makeDefault(@Param("owner") long owner, @Param("id") long id);

    @Update("""
        UPDATE floor_plans SET canvas_width=#{p.canvasWidth}, canvas_height=#{p.canvasHeight},
          background_color=#{p.backgroundColor}, background_image=#{p.backgroundImage}, version=version+1
        WHERE owner_id=#{owner} AND id=#{id} AND version=#{p.version}
        """)
    int save(@Param("owner") long owner, @Param("id") long id, @Param("p") FloorPlanLayoutInput input);

    @Delete("DELETE FROM floor_plans WHERE owner_id=#{owner} AND id=#{id} AND version=#{version}")
    int delete(@Param("owner") long owner, @Param("id") long id, @Param("version") int version);
}
