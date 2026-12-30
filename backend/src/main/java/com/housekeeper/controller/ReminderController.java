package com.housekeeper.controller;

import static com.housekeeper.services.PluginEvent.Kind.*;
import com.housekeeper.services.CurrentAccount;
import com.housekeeper.services.PluginEvents;
import com.housekeeper.services.ResourceNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@Access(Access.Level.MEMBER)
@RequestMapping("/api/reminders")
@org.springframework.transaction.annotation.Transactional
public class ReminderController {
    private final PluginEvents events;
    private final JdbcTemplate db;
    private final CurrentAccount account;

    public ReminderController(JdbcTemplate db, CurrentAccount account, PluginEvents events) {
        this.events = events;
        this.db=db;
        this.account=account;
    }

    public record Input(@NotBlank @Size(max=300) String content, LocalDateTime remindAt) {}
    public record Reminder(long id,String content,LocalDateTime remindAt) {}

    @GetMapping
    public List<Reminder> list() {
        return db.query("""
            SELECT id,content,remind_at FROM reminders WHERE owner_id=?
            ORDER BY remind_at IS NULL,remind_at,id
            """,(row,i)->new Reminder(row.getLong(1),row.getString(2),row.getObject(3,LocalDateTime.class)),account.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void create(@Valid @RequestBody Input input) {
        db.update("INSERT INTO reminders(owner_id,content,remind_at) VALUES(?,?,?)",
                account.id(),input.content().strip(),input.remindAt());
        events.emit(REMINDER_CREATED, 1);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void complete(@PathVariable long id) {
        if (db.update("DELETE FROM reminders WHERE owner_id=? AND id=?",account.id(),id)==0)
            throw new ResourceNotFoundException();
        events.emit(REMINDER_COMPLETED, 1);
    }
}
