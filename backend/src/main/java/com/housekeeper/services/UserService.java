package com.housekeeper.services;

import com.housekeeper.dto.PasswordPolicy;
import com.housekeeper.dto.UserInput;
import com.housekeeper.mappers.GeneratedKey;
import com.housekeeper.mappers.UserMapper;
import com.housekeeper.model.User;
import java.util.List;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {
    private final UserMapper users;
    private final Pbkdf2PasswordEncoder passwords = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();

    private final PgMemoryStore vectors;
    private final AvatarStorage avatars;

    public UserService(UserMapper users, PgMemoryStore vectors, AvatarStorage avatars) {
        this.avatars=avatars;
        this.vectors = vectors;
        this.users = users;
    }

    public User login(String name, String password) {
        User user = users.active(name.strip());
        return user != null && passwords.matches(password, users.hash(user.id())) ? user : null;
    }

    public boolean available(String name) {
        String username = name == null ? "" : name.strip();
        return !username.isEmpty() && username.length() <= 64
                && !"admin".equalsIgnoreCase(username) && users.taken(username) == 0;
    }

    private String digest(String code) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public String issue(User actor, long id) {
        if (id != actor.id() && (!"admin".equals(actor.username()) || !"ADMIN".equals(actor.role())))
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN);
        User target = id == actor.id() ? actor : find(id);
        if (id != actor.id() && (
                "ADMIN".equals(target.role()) || "admin".equalsIgnoreCase(target.username())))
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN);
        String code = java.util.UUID.randomUUID().toString().replace("-", "");
        if (users.issue(id, target.passwordVersion(), target.role(), digest(code),
                System.currentTimeMillis() + 900_000L) != 1) throw new InvalidPassword();
        return code;
    }

    public void recover(String name, String code, String password) {
        requireStrong(password);
        String hash = passwords.encode(password);
        if (users.recover(name.strip(), digest(code), System.currentTimeMillis(), hash) != 1)
            throw new InvalidPassword();
    }

    public static class UsernameTaken extends RuntimeException {}

    public static class InvalidPassword extends RuntimeException {}

    @Transactional
    public void changePassword(long id, String current, String replacement) {
        String hash = users.hash(id);
        requireStrong(replacement);
        if (hash == null || current.equals(replacement) || !passwords.matches(current, hash)
                || users.changePassword(id, hash, passwords.encode(replacement)) != 1)
            throw new InvalidPassword();
    }

    public UserMapper.SessionIdentity session(long id) { return users.session(id); }

    public User active(long id) {
        User user = users.find(id);
        return user != null && "ACTIVE".equals(user.status()) ? user : null;
    }

    public List<User> list() {
        return users.list();
    }

    public User find(long id) {
        return ResourceNotFoundException.required(users.find(id));
    }

    @Transactional
    public User create(UserInput input) {
        requireStrong(input.password());
        if (users.taken(input.username()) > 0) throw new UsernameTaken();
        var key = new GeneratedKey();
        users.insert(input, passwords.encode(input.password()), key);
        users.createRole(key.id);
        users.createConfig(key.id);
        users.createFamily(key.id);
        users.joinFamily(key.id);
        return find(key.id);
    }

    @Transactional
    public User update(long id, UserInput input) {
        if (input.password() != null) requireStrong(input.password());
        if (users.takenByOther(input.username(), id) > 0) throw new UsernameTaken();
        users.update(id, input, input.password() == null ? null : passwords.encode(input.password()));
        if (input.role() != null) users.setRole(id, input.role());
        return find(id);
    }

    @Transactional
    public User assignRole(long actor, long id, String role) {
        User target = find(id);
        if (id == actor || "admin".equalsIgnoreCase(target.username())) throw new ProtectedAccount();
        users.updateRole(id, role);
        users.setRole(id, role);
        return find(id);
    }

    public static class ProtectedAccount extends RuntimeException {}

    private static void requireStrong(String password) {
        if (!PasswordPolicy.accepts(password)) throw new InvalidPassword();
    }

    @Transactional
    public void delete(long id) {
        // All cross-table mutations acquire the membership row before users.
        users.removeMembership(id);
        if(users.lock(id)==null) throw new ResourceNotFoundException();
        avatars.removeAfterCommit(users.avatar(id));
        if (users.delete(id) == 0) throw new ResourceNotFoundException();
        vectors.remove(id,null,0);
    }
}
