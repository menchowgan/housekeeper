package com.housekeeper.controller;

import com.housekeeper.model.User;
import com.housekeeper.services.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Access(Access.Level.ADMIN)
@RequestMapping("/api/admin/users")
public class AdminController {
    private final CurrentAccount account;
    private final UserService users;

    public AdminController(CurrentAccount account, UserService users) {
        this.account = account;
        this.users = users;
    }

    @ModelAttribute
    void authorize() {
        if (!account.administrator()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @GetMapping
    List<User> list() { return users.list(); }

    public record RoleInput(@NotNull @Pattern(regexp="USER|ADMIN|MEMBER") String role) {}

    @PutMapping("/{id}/role")
    User assign(@PathVariable long id, @Valid @RequestBody RoleInput input) {
        return users.assignRole(account.id(), id, input.role());
    }
}
