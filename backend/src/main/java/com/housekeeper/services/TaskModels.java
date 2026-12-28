package com.housekeeper.services;

import com.housekeeper.model.ModelConfig.Tasks;
import java.util.*;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class TaskModels {
    private final JdbcTemplate db;
    private final ModelCatalog catalog;
    final String localFact;
    final String defaultEmbedding;
    final List<String> embeddings;
    private static final Tasks DEFAULTS = new Tasks("", "", "", "");

    public TaskModels(JdbcTemplate db, ModelCatalog catalog,
            @Value("${HK_FACT_MODEL:qwen3:4b}") String localFact,
            @Value("${HK_EMBED_MODEL:qwen3-embedding:0.6b}") String embedding,
            @Value("${HK_EMBED_MODELS:}") String extra) {
        this.db=db;
        this.catalog=catalog;
        this.localFact=localFact;
        this.defaultEmbedding=embedding;
        embeddings=Stream.concat(Stream.of(embedding), Arrays.stream(extra.split(",")))
                .map(String::strip).filter(s->!s.isEmpty()).distinct().toList();
    }

    Tasks get(long owner, String provider) {
        return db.query("""
                SELECT summary_model,inventory_model,fact_model,embed_model
                FROM assistant_task_models WHERE user_id=? AND provider=?
                """, (r,n)->new Tasks(r.getString(1),r.getString(2),r.getString(3),r.getString(4)),
                owner,provider).stream().findFirst().orElse(DEFAULTS);
    }

    String embedding(long owner,String provider) {
        String requested=get(owner,provider).embedding();
        return embeddings.contains(requested) ? requested : defaultEmbedding;
    }

    // Called inside the settings transaction while the account config row is locked.
    void save(long owner,String provider,Tasks tasks,boolean hasKey) {
        if(tasks==null) return;
        for(String name:new String[]{tasks.summary(),tasks.inventory(),tasks.extraction()}) {
            if(name==null || name.length()>128) throw new ModelCatalog.InvalidModel();
            if(!name.isEmpty()) catalog.require(provider,name);
        }
        if(!tasks.extraction().isEmpty() && !hasKey) throw new AssistantService.MissingKey();
        if(tasks.embedding()==null || tasks.embedding().length()>128 ||
                (!tasks.embedding().isEmpty() && !embeddings.contains(tasks.embedding())))
            throw new ModelCatalog.InvalidModel();
        db.update("DELETE FROM assistant_task_models WHERE user_id=? AND provider=?",owner,provider);
        db.update("""
                INSERT INTO assistant_task_models(user_id,provider,summary_model,inventory_model,fact_model,embed_model)
                VALUES(?,?,?,?,?,?)
                """,owner,provider,tasks.summary(),tasks.inventory(),tasks.extraction(),tasks.embedding());
    }
}
