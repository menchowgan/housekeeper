package com.housekeeper.controller;

import com.housekeeper.dto.*;
import com.housekeeper.model.User;
import com.housekeeper.services.UserService;
import com.housekeeper.services.CurrentAccount;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Validated
@Access(Access.Level.BASIC)
@RequestMapping("/api/auth")
public class AuthController {
    private final UserService users;

    private final CurrentAccount account;

    public AuthController(UserService users, CurrentAccount account) {
        this.account = account;
        this.users = users;
    }

    private User establish(HttpServletRequest request, User user) {
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        HttpSession previous = request.getSession(false);
        if (previous != null) previous.invalidate();
        request.getSession().setAttribute("userId", user.id());
        request.getSession().setAttribute("passwordVersion", user.passwordVersion());
        return user;
    }

    @GetMapping("/username")
    java.util.Map<String,Boolean> username(@RequestParam @NotBlank @Size(max=64) String username) {
        return java.util.Map.of("available", users.available(username));
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    User register(@Valid @RequestBody RegisterInput input, HttpServletRequest request) {
        if ("admin".equalsIgnoreCase(input.username()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return establish(request, users.create(new UserInput(input.username(), "ACTIVE", "USER", input.password())));
    }

    @PostMapping("/login")
    User login(@Valid @RequestBody Credentials input, HttpServletRequest request) {
        return establish(request, users.login(input.username(), input.password()));
    }

    record Recovery(@NotBlank @Size(max=64) String username,
                    @NotBlank @Size(max=64) String code,
                    @NotBlank @StrongPassword String newPassword) {
        Recovery {
            if (username != null) username = username.strip();
        }
    }

    @PostMapping(value="/recovery-code/{id}", consumes="application/json")
    java.util.Map<String,String> issue(@PathVariable long id) {
        return java.util.Map.of("code", users.issue(account.user(), id));
    }

    @PutMapping("/recover")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void recover(@Valid @RequestBody Recovery input) {
        users.recover(input.username(), input.code(), input.newPassword());
    }

    @GetMapping("/me")
    User me() {
        return account.user();
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@Valid @RequestBody PasswordChange input, HttpSession session) {
        users.changePassword(account.id(), input.currentPassword(), input.newPassword());
        session.invalidate();
    }

    @PostMapping(value="/logout", consumes="application/json")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
    }
}
