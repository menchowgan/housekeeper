package com.housekeeper.controller;

import com.housekeeper.services.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Access(Access.Level.MEMBER)
@RequestMapping("/api/assistant/memories")
public class FactController {
    private final CurrentAccount account;
    private final FactService facts;
    public FactController(CurrentAccount account,FactService facts) {
        this.account=account;
        this.facts=facts;
    }

    record Change(@NotBlank String action,@NotNull Integer version,@Size(max=320) String text) {}

    record Create(@NotBlank @Pattern(regexp="preference|storage|rule|size|brand") String category,
                  @NotBlank @Size(max=80) String subject,@NotBlank @Size(max=320) String text,
                  @NotNull Boolean inventory) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    void create(@RequestParam @NotBlank @Size(max=32) String provider,@Valid @RequestBody Create input) {
        facts.create(account.id(),provider,input.category(),input.subject(),input.text(),input.inventory());
    }

    @GetMapping
    List<FactService.Fact> list(@RequestParam String provider) {
        return facts.list(account.id(),provider);
    }
    @PostMapping("/import")
    int migrate(@RequestParam String provider) {
        return facts.importHistory(account.id(),provider);
    }
    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@PathVariable long id,@RequestParam String provider,@Valid @RequestBody Change change) {
        facts.change(account.id(),provider,id,change.version(),change.action(),change.text());
    }
}
