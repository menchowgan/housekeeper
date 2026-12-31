package com.housekeeper.services;

import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
public class ProfileService {
    public record Profile(@NotNull @Size(max=32) String nickname,
                          @Size(max=180000) String avatar,
                          @NotNull @Size(max=12) List<@NotBlank @Size(max=24) String> interests,
                          @NotNull @PositiveOrZero Long version) {}

    private final AvatarStorage storage;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public ProfileService(JdbcTemplate db,ObjectMapper json,AvatarStorage storage) {
        this.storage=storage;
        this.db=db;
        this.json=json;
    }

    public Profile get(long owner) {
        return db.query("SELECT nickname,avatar,interests,version FROM user_profiles WHERE user_id=?",
                (rs,n)->new Profile(rs.getString(1),url(rs.getString(2)),
                        List.of(json.readValue(rs.getString(3),String[].class)),rs.getLong(4)),owner)
                .stream().findFirst().orElseGet(()->new Profile("",null,List.of(),0L));
    }

    private String url(String key) {
        return key==null?null:AvatarStorage.PREFIX+key;
    }

    public boolean visible(long actor,String key) {
        return db.queryForObject("""
            SELECT COUNT(*) FROM family_members a JOIN family_members b ON a.family_id=b.family_id
            JOIN user_profiles p ON p.user_id=b.user_id WHERE a.user_id=? AND p.avatar=?
            """,Integer.class,actor,key)>0;
    }

    public boolean owns(long owner,String key) {
        return db.queryForObject("SELECT COUNT(*) FROM user_profiles WHERE user_id=? AND avatar=?",
                Integer.class,owner,key)==1;
    }

    @org.springframework.transaction.annotation.Transactional
    public Profile save(long owner,Profile input,byte[] upload) {
        record Previous(String key,long version) {}
        var previous=db.query("SELECT avatar,version FROM user_profiles WHERE user_id=? FOR UPDATE",
                (r,n)->new Previous(r.getString(1),r.getLong(2)),owner)
                .stream().findFirst().orElse(new Previous(null,0));
        if(input.version()!=previous.version()) throw new ResponseStatusException(HttpStatus.CONFLICT);
        String key=null;
        if(upload!=null) {
            key=storage.create(upload);
        } else if(input.avatar()!=null) {
            if(input.avatar().startsWith("data:")) key=storage.create(AvatarStorage.legacy(input.avatar()));
            else if(input.avatar().equals(url(previous.key()))) key=previous.key();
            else throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if(!Objects.equals(key,previous.key())) storage.removeAfterCommit(previous.key());
        var tags=new LinkedHashMap<String,String>();
        for(String raw:input.interests()) {
            String tag=raw.strip();
            tags.putIfAbsent(tag.toLowerCase(Locale.ROOT),tag);
        }
        var profile=new Profile(input.nickname().strip(),url(key),List.copyOf(tags.values()),input.version()+1);
        var interests=json.writeValueAsString(profile.interests());
        if(input.version()==0) {
            try {
                db.update("INSERT INTO user_profiles(user_id,nickname,avatar,interests,version) VALUES(?,?,?,?,1)",
                        owner,profile.nickname(),key,interests);
            } catch(DuplicateKeyException stale) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
        } else if(db.update("""
                UPDATE user_profiles SET nickname=?,avatar=?,interests=?,version=version+1
                WHERE user_id=? AND version=?
                """,profile.nickname(),key,interests,owner,input.version())!=1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        return profile;
    }
}
