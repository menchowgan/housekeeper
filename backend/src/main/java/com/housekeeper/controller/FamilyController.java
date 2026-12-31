package com.housekeeper.controller;

import com.housekeeper.services.FamilyService;
import com.housekeeper.services.FamilyService.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;

@RestController
@Access(Access.Level.BASIC)
@RequestMapping("/api/family")
public class FamilyController {
    private final FamilyService service;
    public FamilyController(FamilyService service) { this.service=service; }
    record Name(@NotBlank @Size(max=48) String name) {}
    record Invitation(@NotBlank @Size(max=64) String username,@NotNull Role role) {}
    record Permission(@NotNull Role role) {}

    @GetMapping Home home() { return service.get(); }
    @GetMapping("/search") Person search(@RequestParam @NotBlank @Size(max=64) String username,jakarta.servlet.http.HttpSession session) {
        var person=service.search(username);
        if(person.avatar()!=null) session.setAttribute("familyAvatar",person.avatar());
        return person;
    }
    @PutMapping @ResponseStatus(HttpStatus.NO_CONTENT)
    void rename(@RequestBody @Valid Name input) { service.rename(input.name()); }
    @PostMapping("/invitations") @ResponseStatus(HttpStatus.NO_CONTENT)
    void invite(@RequestBody @Valid Invitation input) { service.invite(input.username(),input.role()); }
    @PostMapping("/invitations/{id}/{action:accept|reject|cancel}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void respond(@PathVariable @Size(max=36) String id,@PathVariable String action) { service.respond(id,action); }
    @PutMapping("/members/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@PathVariable @Positive long id,@RequestBody @Valid Permission input) { service.member(id,input.role()); }
    @DeleteMapping("/members/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable @Positive long id) { service.member(id,null); }
}
