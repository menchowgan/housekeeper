package com.housekeeper.controller;

import com.housekeeper.dto.UserInput;
import com.housekeeper.model.User;
import com.housekeeper.services.UserService;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserService users;
    private final String token;

    public UserController(UserService users, @Value("${USER_ADMIN_TOKEN:}") String token) {
        this.users = users;
        this.token = token;
    }

    @ModelAttribute
    void authorize(@RequestHeader(value = "Authorization", defaultValue = "") String header) {
        if (token.isBlank() || !MessageDigest.isEqual(("Bearer " + token).getBytes(StandardCharsets.UTF_8),
                header.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    @GetMapping
    List<User> list() {
        return users.list();
    }

    @GetMapping("/{id}")
    User find(@PathVariable long id) {
        return users.find(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    User create(@Valid @RequestBody UserInput input) {
        if (input.password() == null || input.password().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return users.create(input);
    }

    @PutMapping("/{id}")
    User update(@PathVariable long id, @Valid @RequestBody UserInput input) {
        if (input.password() != null && input.password().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return users.update(id, input);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long id) {
        users.delete(id);
    }
}
