package com.housekeeper.services;

import jakarta.validation.constraints.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class PromptSettings {
    public record Texts(@NotBlank @Size(max=3000) String chat, @NotBlank @Size(max=1500) String stock,
                        @NotBlank @Size(max=1500) String summary, @NotBlank @Size(max=1500) String fact) {}
    public record View(long revision, Texts current, Texts defaults) {}
    static final Texts DEFAULTS=new Texts(
            "You are a household assistant. Reply in the user's language.",
            "Use tools only when needed. Clarify ambiguous matches.",
            "Summarize earlier chat in the user's language. Merge prior notes. Keep goals, constraints, exact quantities, corrections, decisions and open questions. Distinguish pending from completed.",
            "只从这条用户原文中找出一个明确、长期有效的个人偏好、收纳惯例或家庭规则。");
    private final JdbcTemplate db;
    private final String factRules;

    public PromptSettings(JdbcTemplate db) throws IOException {
        this.db=db;
        factRules=new ClassPathResource("memory-prompt.txt").getContentAsString(StandardCharsets.UTF_8);
    }

    public View read(long owner,String provider) {
        return db.query("SELECT revision,chat,stock,summary_text,fact FROM assistant_prompts WHERE user_id=? AND provider=?",
                (rs,n)->new View(rs.getLong(1),new Texts(
                    Objects.requireNonNullElse(rs.getString(2),DEFAULTS.chat()),
                    Objects.requireNonNullElse(rs.getString(3),DEFAULTS.stock()),
                    Objects.requireNonNullElse(rs.getString(4),DEFAULTS.summary()),
                    Objects.requireNonNullElse(rs.getString(5),DEFAULTS.fact())),DEFAULTS),owner,provider)
                .stream().findFirst().orElse(new View(0,DEFAULTS,DEFAULTS));
    }

    // Store only overrides so restored prompts follow future application defaults.
    private static String override(String text,String standard) {
        return text.strip().equals(standard)?null:text.strip();
    }

    View save(long owner,String provider,long revision,Texts texts) {
        if(db.queryForObject("SELECT COUNT(*) FROM assistant_prompt_books WHERE user_id=? AND provider=?",Integer.class,owner,provider)>0
                || read(owner,provider).revision()!=revision)
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT);
        String sql=revision==0 ? """
                INSERT INTO assistant_prompts(revision,chat,stock,summary_text,fact,user_id,provider)
                VALUES (?,?,?,?,?,?,?)
                """ : """
                UPDATE assistant_prompts SET revision=?,chat=?,stock=?,summary_text=?,fact=?
                WHERE user_id=? AND provider=?
                """;
        db.update(sql,revision+1,override(texts.chat(),DEFAULTS.chat()),override(texts.stock(),DEFAULTS.stock()),
                override(texts.summary(),DEFAULTS.summary()),override(texts.fact(),DEFAULTS.fact()),owner,provider);
        return read(owner,provider);
    }

    String extraction(String instruction) {
        return instruction+"\n"+factRules;
    }
}
