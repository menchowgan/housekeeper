package com.housekeeper.controller;

import com.housekeeper.services.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.*;

@RestController
@RequestMapping("/api/assistant/sessions")
public class ChatSessionController {
    private final FactService facts;
    private final PgMemoryStore vectors;
    private final CurrentAccount account;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public ChatSessionController(CurrentAccount account, JdbcTemplate db, ObjectMapper json, PgMemoryStore vectors, FactService facts) {
        this.facts = facts;
        this.vectors = vectors;
        this.account = account;
        this.db = db;
        this.json = json;
    }

    record Summary(String id, String title, long updatedAt) {}
    record History(long revision, JsonNode turns) {}
    record Create(@NotBlank @Size(max=32) String provider) {}
    record Digest(@NotBlank @Size(max=1600) String text, @Positive int covered, boolean inventory, boolean partial) {}
    record Turn(@NotBlank @Size(max=16000) String question, @NotBlank String answer,
                @NotNull Boolean inventory, AssistantService.Usage usage, @Valid Digest digest) {}
    record Update(@PositiveOrZero long revision, @NotNull List<@NotNull @Valid Turn> turns, Boolean extract) {}

    @GetMapping
    List<Summary> list(@RequestParam String provider) {
        return db.query("SELECT id,title,updated_at FROM assistant_sessions WHERE owner_id=? AND provider=? ORDER BY updated_at DESC,id",
                (rs, n) -> new Summary(rs.getString(1), rs.getString(2), rs.getTimestamp(3).getTime()), account.id(), provider);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Summary create(@Valid @RequestBody Create input) {
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO assistant_sessions(id,owner_id,provider,turns) VALUES(?,?,?,'[]')",
                id, account.id(), input.provider());
        return new Summary(id, "", System.currentTimeMillis());
    }

    @GetMapping("/{id}/memory-count")
    int memoryCount(@PathVariable String id) {
        return db.queryForObject("""
                SELECT COUNT(*) FROM assistant_facts WHERE session_id=? AND owner_id=?
                AND state IN ('active','paused','replaced')
                """,Integer.class,id,account.id());
    }

    @GetMapping("/{id}")
    History get(@PathVariable String id) {
        return db.query("SELECT revision,turns FROM assistant_sessions WHERE id=? AND owner_id=?",
                (rs, n) -> new History(rs.getLong(1), json.readTree(rs.getString(2))), id, account.id())
                .stream().findFirst().orElseThrow(ResourceNotFoundException::new);
    }

    @org.springframework.transaction.annotation.Transactional
    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@PathVariable String id, @Valid @RequestBody Update input) {
        History previous;
        try { previous = get(id); }
        catch (ResourceNotFoundException missing) { throw new ResponseStatusException(HttpStatus.CONFLICT); }
        String question = input.turns().isEmpty() ? "" : input.turns().getFirst().question();
        String title = question.substring(0, question.offsetByCodePoints(0, Math.min(60, question.codePointCount(0, question.length()))));
        int count = db.update("""
                UPDATE assistant_sessions SET title=?, turns=?, revision=revision+1, updated_at=CURRENT_TIMESTAMP(6)
                WHERE id=? AND owner_id=? AND revision=?
                """, title, json.writeValueAsString(input.turns()), id, account.id(), input.revision());
        if (count == 0) throw new ResponseStatusException(HttpStatus.CONFLICT);
        facts.sync(id,previous.turns(),json.valueToTree(input.turns()),Boolean.TRUE.equals(input.extract()));
        if (input.turns().isEmpty()) vectors.remove(account.id(),id,0);
    }

    @org.springframework.transaction.annotation.Transactional
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id,@RequestParam(defaultValue="false") boolean forgetMemories) {
        var owned=db.queryForList("SELECT id FROM assistant_sessions WHERE id=? AND owner_id=? FOR UPDATE",
                String.class,id,account.id());
        if (owned.isEmpty()) throw new ResourceNotFoundException();
        facts.detach(id,0,forgetMemories);
        if (db.update("DELETE FROM assistant_sessions WHERE id=? AND owner_id=?", id, account.id()) == 0)
            throw new ResourceNotFoundException();
        vectors.remove(account.id(),id,0);
    }
}
