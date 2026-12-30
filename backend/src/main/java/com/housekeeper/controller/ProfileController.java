package com.housekeeper.controller;

import com.housekeeper.services.CurrentAccount;
import com.housekeeper.services.ProfileService;
import com.housekeeper.services.ProfileService.Profile;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import org.springframework.web.bind.annotation.*;

@RestController
@Access(Access.Level.BASIC)
@RequestMapping("/api/profile")
public class ProfileController {
    private final CurrentAccount account;
    private final ProfileService profiles;

    public ProfileController(CurrentAccount account,ProfileService profiles) {
        this.account=account;
        this.profiles=profiles;
    }

    @GetMapping
    public Profile get() { return profiles.get(account.id()); }

    @PutMapping(consumes=MediaType.APPLICATION_JSON_VALUE)
    public Profile update(@Valid @RequestBody Profile input) { return profiles.save(account.id(),input,null); }

    @PutMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public Profile upload(@Valid @RequestPart("profile") Profile input,
                          @RequestPart("avatar") MultipartFile avatar) throws IOException {
        return profiles.save(account.id(),input,avatar.getBytes());
    }
}
