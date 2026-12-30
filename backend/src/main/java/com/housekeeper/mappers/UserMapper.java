package com.housekeeper.mappers;

import com.housekeeper.model.User;
import com.housekeeper.dto.UserInput;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface UserMapper {
    String SELECT = """
        SELECT u.id, u.username, u.status, r.code AS role, u.created_at, u.updated_at, u.password_version
        FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
        """;

    @Select("SELECT id FROM users WHERE id=#{id} FOR UPDATE")
    Long lock(long id);

    @Select("SELECT avatar FROM user_profiles WHERE user_id=#{id} FOR UPDATE")
    String avatar(long id);

    @Select(SELECT + " ORDER BY u.id DESC")
    List<User> list();

    @Select(SELECT + " WHERE u.id=#{id}")
    User find(long id);

    @Select(SELECT + " WHERE username=#{name} AND status='ACTIVE'")
    User active(String name);

    @Select("SELECT password_hash FROM users WHERE id=#{id}")
    String hash(long id);

    @Insert("""
        INSERT INTO users(username, status, role, password_hash)
        VALUES(#{u.username}, COALESCE(#{u.status}, 'ACTIVE'), COALESCE(#{u.role}, 'USER'), #{hash})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "key.id")
    void insert(@Param("u") UserInput input, @Param("hash") String hash, @Param("key") GeneratedKey key);

    @Insert("INSERT INTO user_configs(user_id) VALUES(#{id})")
    void createConfig(long id);

    @Update("""
        UPDATE users SET recovery_hash=NULL, username=#{u.username}, status=COALESCE(#{u.status}, status),
            role=COALESCE(#{u.role}, role),
            password_version=password_version+CASE WHEN #{hash} IS NULL THEN 0 ELSE 1 END,
            password_hash=COALESCE(#{hash}, password_hash)
        WHERE id=#{id}
        """)
    void update(@Param("id") long id, @Param("u") UserInput input, @Param("hash") String hash);

    @Insert("INSERT INTO user_roles(user_id,role_id) SELECT #{id},r.id FROM roles r JOIN users u ON r.code=u.role WHERE u.id=#{id}")
    void createRole(long id);

    @Update("UPDATE users SET recovery_hash=NULL, role=#{role}, updated_at=CURRENT_TIMESTAMP WHERE id=#{id}")
    void updateRole(@Param("id") long id, @Param("role") String role);

    @Update("UPDATE user_roles SET role_id=(SELECT id FROM roles WHERE code=#{role}) WHERE user_id=#{id}")
    void setRole(@Param("id") long id, @Param("role") String role);

    @Update("""
        UPDATE users SET recovery_hash=NULL, password_hash=#{replacement}, password_version=password_version+1
        WHERE id=#{id} AND status='ACTIVE' AND password_hash=#{previous}
        """)
    int changePassword(@Param("id") long id, @Param("previous") String previous,
                       @Param("replacement") String replacement);

    @Update("""
        UPDATE users SET recovery_hash=#{hash}, recovery_until=#{until}
        WHERE id=#{id} AND status='ACTIVE' AND password_version=#{version} AND role=#{role}
        """)
    int issue(long id, long version, String role, String hash, long until);

    @Update("""
        UPDATE users SET recovery_hash=NULL, recovery_until=NULL, password_hash=#{replacement},
            password_version=password_version+1
        WHERE username=#{name} AND status='ACTIVE' AND recovery_hash=#{hash} AND recovery_until>#{now}
        """)
    int recover(String name, String hash, long now, String replacement);

    @Delete("DELETE FROM users WHERE id=#{id}")
    int delete(long id);
}
