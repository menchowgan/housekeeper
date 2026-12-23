package com.housekeeper.mappers;

import com.housekeeper.dto.SettingsInput;
import com.housekeeper.model.ModelConfig;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ConfigMapper {
    @Select("SELECT api_key, max_context, temperature, compression_rounds FROM user_configs WHERE user_id=#{id}")
    ModelConfig find(long id);

    @Update("""
        UPDATE user_configs SET api_key=CASE WHEN COALESCE(#{s.clearKey}, FALSE) THEN NULL ELSE COALESCE(#{secret},api_key) END,
          max_context=#{s.context}, temperature=#{s.temperature}, compression_rounds=#{s.rounds}
        WHERE user_id=#{id}
        """)
    void save(@Param("id") long id, @Param("s") SettingsInput settings, @Param("secret") String secret);
}
