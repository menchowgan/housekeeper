package com.housekeeper.services;

import com.housekeeper.mappers.ConfigMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
public class PromptLibrary {
    public record Entry(@NotBlank @Size(max=60) String title, @NotBlank @Size(max=3000) String text,
                        @NotNull @Pattern(regexp="chat|stock|fact|summary") String task, boolean enabled,
                        @NotNull @Pattern(regexp="always|keyword|inventory|memory|retry|add|batch|query|expiry|shopping") String trigger,
                        @NotNull @Size(max=160) String keywords) {}
    public record Group(@NotBlank @Size(max=60) String name, boolean enabled,
                        @NotNull @Size(max=40) List<@NotNull @Valid Entry> entries) {}
    public record Preset(@NotNull @Pattern(regexp="[a-zA-Z0-9_-]{1,48}") String id,
                         @NotBlank @Size(max=60) String name, @NotNull @Size(min=1,max=20) List<@NotNull @Valid Group> groups) {}
    public record Book(@PositiveOrZero long revision, @NotBlank String defaultId,
                       @NotNull @Size(min=1,max=24) List<@NotNull @Valid Preset> presets) {
        Preset pick(String id) {
            return presets.stream().filter(p->p.id().equals(id)).findFirst().orElseGet(()->
                    presets.stream().filter(p->p.id().equals(defaultId)).findFirst().orElseThrow());
        }
    }
    public record Options(String defaultId,String selected,List<Map<String,String>> presets) {}
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final ConfigMapper configs;
    private final PromptSettings legacy;

    public PromptLibrary(JdbcTemplate db,ObjectMapper json,ConfigMapper configs,PromptSettings legacy) {
        this.db=db;
        this.json=json;
        this.configs=configs;
        this.legacy=legacy;
    }

    private static Entry entry(String name,String task,String text) {
        return new Entry(name,text,task,true,"always","");
    }

    private static Preset seed(PromptSettings.Texts texts) {
        return new Preset("base","家庭管家",List.of(
                new Group("助手行为",true,List.of(entry("日常对话","chat",texts.chat()),entry("库存操作","stock",texts.stock()))),
                new Group("后台任务",true,List.of(entry("上下文总结","summary",texts.summary()),entry("记忆提取","fact",texts.fact())))));
    }

    public Preset template() { return seed(PromptSettings.DEFAULTS); }

    public Book read(long owner,String provider) {
        return db.query("SELECT body FROM assistant_prompt_books WHERE user_id=? AND provider=?",
                (r,n)->json.readValue(r.getString(1),Book.class),owner,provider).stream().findFirst().orElseGet(()->{
            var old=legacy.read(owner,provider);
            return new Book(old.revision(),"base",List.of(seed(old.current())));
        });
    }

    public static void validate(Preset preset) {
        int count=0;
        for(var group:preset.groups()) for(var e:group.entries()) {
            if(++count>80 || e.trigger().equals("keyword") && e.keywords().replaceAll("[,，\\s]","").isEmpty())
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    @Transactional
    public Book save(long owner,String provider,Book book) {
        ResourceNotFoundException.required(configs.lock(owner));
        var previous=read(owner,provider);
        if(previous.revision()!=book.revision()) throw new ResponseStatusException(HttpStatus.CONFLICT);
        var ids=new HashSet<String>();
        for(var preset:book.presets()) {
            validate(preset);
            if(!ids.add(preset.id())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if(!ids.contains(book.defaultId())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var next=new Book(book.revision()+1,book.defaultId(),book.presets());
        String encoded=json.writeValueAsString(next);
        if(encoded.length()>500000) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        db.update("""
                INSERT INTO assistant_prompt_books(user_id,provider,body) VALUES(?,?,?)
                ON DUPLICATE KEY UPDATE body=?
                """,owner,provider,encoded,encoded);
        for(var p:previous.presets()) if(!ids.contains(p.id()))
            db.update("""
                    DELETE FROM assistant_prompt_bindings WHERE preset_id=? AND session_id IN
                    (SELECT id FROM assistant_sessions WHERE owner_id=? AND provider=?)
                    """,p.id(),owner,provider);
        return next;
    }

    private String binding(long owner,String provider,String session) {
        if(session==null || session.isBlank()) return "";
        return db.queryForList("""
                SELECT COALESCE(b.preset_id,'') FROM assistant_sessions s
                LEFT JOIN assistant_prompt_bindings b ON b.session_id=s.id
                WHERE s.id=? AND s.owner_id=? AND s.provider=?
                """,String.class,session,owner,provider).stream().findFirst().orElseThrow(ResourceNotFoundException::new);
    }

    public Preset resolve(long owner,String provider,String session) {
        return read(owner,provider).pick(binding(owner,provider,session));
    }

    public Options options(long owner,String provider,String session) {
        var book=read(owner,provider);
        return new Options(book.defaultId(),binding(owner,provider,session),
                book.presets().stream().map(p->Map.of("id",p.id(),"name",p.name())).toList());
    }

    @Transactional
    public Options bind(long owner,String provider,String session,String id) {
        ResourceNotFoundException.required(configs.lock(owner));
        if(session.isBlank() || (!id.isEmpty() && read(owner,provider).presets().stream().noneMatch(p->p.id().equals(id))))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        binding(owner,provider,session);
        db.update("DELETE FROM assistant_prompt_bindings WHERE session_id=?",session);
        if(!id.isEmpty()) db.update("INSERT INTO assistant_prompt_bindings(session_id,preset_id) VALUES(?,?)",session,id);
        return options(owner,provider,session);
    }
}
