package com.housekeeper.controller;

import com.housekeeper.services.*;
import java.nio.file.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@Access(Access.Level.BASIC)
public class AvatarController {
    private final CurrentAccount account;
    private final ProfileService profiles;
    private final AvatarStorage storage;

    public AvatarController(CurrentAccount account,ProfileService profiles,AvatarStorage storage) {
        this.account=account;
        this.profiles=profiles;
        this.storage=storage;
    }

    @GetMapping("/api/files/avatars/{file}")
    public ResponseEntity<?> image(@PathVariable String file, jakarta.servlet.http.HttpSession session,
            @RequestHeader(value="X-HK-File-Proxy",defaultValue="") String proxy) {
        String key="avatars/"+file;
        Path path=storage.resolve(key);
        if((!(AvatarStorage.PREFIX+key).equals(session.getAttribute("familyAvatar")) && !profiles.visible(account.id(),key)) || !Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))
            throw new ResourceNotFoundException();
        var response=ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG)
                .header("X-Content-Type-Options","nosniff")
                .cacheControl(CacheControl.noCache().cachePrivate());
        if("nginx".equals(proxy)) return response.header("X-Accel-Redirect","/_private/"+key).build();
        // Native development without the Docker proxy.
        return response.body(new FileSystemResource(path));
    }
}
