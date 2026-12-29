package com.housekeeper.mappers;

import com.housekeeper.dto.SettingsInput;
import com.housekeeper.dto.ContextPolicy;
import com.housekeeper.model.ModelConfig;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ConfigMapper {
    @Select("SELECT api_key, max_context, temperature, compression_rounds FROM user_configs WHERE user_id=#{id}")
    ModelConfig find(long id);

    @Select("SELECT provider, model, api_key, COALESCE(selected,0) FROM user_ai_profiles WHERE user_id=#{id}")
    List<ModelConfig.Profile> profiles(long id);

    @Update("""
        UPDATE user_configs SET max_context=#{s.context}, temperature=#{s.temperature},
          compression_rounds=#{s.rounds}, api_key=CASE WHEN #{original} THEN NULL ELSE api_key END
        WHERE user_id=#{id}
        """)
    void save(@Param("id") long id, @Param("s") SettingsInput settings, @Param("original") boolean original);

    @Update("UPDATE user_ai_profiles SET selected=NULL WHERE user_id=#{id} AND selected=1")
    void deselect(long id);

    @Insert("""
        INSERT INTO user_ai_profiles(user_id,provider,model,api_key,selected)
        VALUES(#{id},#{provider},#{model},#{secret},1)
        ON DUPLICATE KEY UPDATE model=#{model}, api_key=#{secret}, selected=1
        """)
    void selectProfile(@Param("id") long id, @Param("provider") String provider,
                       @Param("model") String model, @Param("secret") String secret);

    @Select("""
        SELECT min_score,top_k,memory_pct,summary_pct,reply_pct
        FROM assistant_context_settings WHERE user_id=#{id} AND provider=#{provider}
        """)
    ContextPolicy policy(@Param("id") long id,@Param("provider") String provider);

    @Insert("""
        INSERT INTO assistant_context_settings(user_id,provider,min_score,top_k,memory_pct,summary_pct,reply_pct)
        VALUES(#{id},#{provider},#{p.threshold},#{p.topK},#{p.memoryPct},#{p.summaryPct},#{p.replyPct})
        ON DUPLICATE KEY UPDATE min_score=#{p.threshold},top_k=#{p.topK},memory_pct=#{p.memoryPct},
            summary_pct=#{p.summaryPct},reply_pct=#{p.replyPct}
        """)
    void savePolicy(@Param("id") long id,@Param("provider") String provider,@Param("p") ContextPolicy policy);

    @Select("SELECT user_id FROM user_configs WHERE user_id=#{id} FOR UPDATE")
    Long lock(long id);
}
