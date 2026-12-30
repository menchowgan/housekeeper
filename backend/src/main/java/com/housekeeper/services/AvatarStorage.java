package com.housekeeper.services;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AvatarStorage {
    public static final String PREFIX="/api/files/";
    private static final Pattern KEY=Pattern.compile("avatars/[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}[.]jpg");
    private final Path root;

    public AvatarStorage(@Value("${HK_UPLOAD_DIR:${user.home}/.housekeeper/uploads}") String directory) {
        root=Path.of(directory).toAbsolutePath().normalize();
    }

    public Path resolve(String key) {
        if(key==null || !KEY.matcher(key).matches()) throw new ResourceNotFoundException();
        Path path=root.resolve(key);
        if(Files.isSymbolicLink(path.getParent()) || Files.isSymbolicLink(path))
            throw new ResourceNotFoundException();
        return path;
    }

    static byte[] legacy(String value) {
        if(!value.startsWith("data:image/jpeg;base64,") || value.length()>180000)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        try { return Base64.getDecoder().decode(value.substring(value.indexOf(',')+1)); }
        catch(IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST); }
    }

    private void validate(byte[] bytes) {
        if(bytes.length==0 || bytes.length>135000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        try(var input=new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var reader=ImageIO.getImageReadersByFormatName("JPEG").next();
            try {
                reader.setInput(input,true,true);
                int width=reader.getWidth(0);
                if(width>256 || width!=reader.getHeight(0) || reader.read(0)==null)
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            } finally { reader.dispose(); }
        } catch(IOException | IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    // The DB reference only becomes visible after the complete file has been written.
    String create(byte[] bytes) {
        validate(bytes);
        String key="avatars/"+UUID.randomUUID()+".jpg";
        Path target=resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Files.createFile(target);
            cleanup(target,TransactionSynchronization.STATUS_ROLLED_BACK);
            Files.write(target,bytes,StandardOpenOption.WRITE);
            return key;
        } catch(IOException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Avatar storage unavailable",e);
        }
    }

    void removeAfterCommit(String key) {
        if(key!=null && KEY.matcher(key).matches()) cleanup(resolve(key),TransactionSynchronization.STATUS_COMMITTED);
    }

    private void cleanup(Path file,int when) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if(status!=when) return;
                try { Files.deleteIfExists(file); }
                catch(IOException e) { LoggerFactory.getLogger(AvatarStorage.class).warn("Avatar cleanup failed"); }
            }
        });
    }
}
