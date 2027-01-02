CREATE TABLE IF NOT EXISTS rooms (
    owner_id BIGINT,
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(2000),
    image_url VARCHAR(2048),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_rooms_name UNIQUE (owner_id, name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS items (
    owner_id BIGINT,
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(2000),
    image_url VARCHAR(2048),
    version BIGINT NOT NULL DEFAULT 1,
    quantity INT NOT NULL DEFAULT 1 CHECK (quantity > 0),
    expires_on DATE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_items_expiry (owner_id, expires_on)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS room_items (
    item_id BIGINT PRIMARY KEY,
    room_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_room_items_room (room_id),
    CONSTRAINT fk_assignment_room FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE CASCADE,
    CONSTRAINT fk_assignment_item FOREIGN KEY (item_id) REFERENCES items(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS floor_plans (
    owner_id BIGINT,
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(500),
    canvas_width INT NOT NULL DEFAULT 1200,
    canvas_height INT NOT NULL DEFAULT 800,
    background_color CHAR(7) NOT NULL DEFAULT '#F8FAFD',
    background_image MEDIUMTEXT,
    default_flag INT DEFAULT NULL,
    version INT NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_plan_default UNIQUE (owner_id, default_flag),
    CONSTRAINT ck_plan_default CHECK (default_flag IS NULL OR default_flag = 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS floor_plan_elements (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    floor_plan_id BIGINT NOT NULL,
    room_id BIGINT,
    element_type VARCHAR(20) NOT NULL,
    furniture_style VARCHAR(20),
    quarter_turns INT,
    floor_material VARCHAR(16),
    x INT NOT NULL,
    y INT NOT NULL,
    width INT NOT NULL,
    height INT NOT NULL,
    fill_color CHAR(7) NOT NULL,
    border_color CHAR(7) NOT NULL,
    label VARCHAR(100),
    points TEXT,
    z_index INT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_plan_order (floor_plan_id, z_index),
    CONSTRAINT fk_plan_element FOREIGN KEY (floor_plan_id) REFERENCES floor_plans(id) ON DELETE CASCADE,
    CONSTRAINT fk_bound_room FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS users (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL UNIQUE,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    role VARCHAR(16) NOT NULL DEFAULT 'USER',
    password_hash VARCHAR(255) NOT NULL,
    password_version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS user_configs (
    user_id BIGINT PRIMARY KEY,
    api_key VARCHAR(2048),
    max_context INT NOT NULL DEFAULT 8192 CHECK (max_context > 0),
    temperature DECIMAL(4,3) NOT NULL DEFAULT 0.7 CHECK (temperature BETWEEN 0 AND 2),
    compression_rounds INT NOT NULL DEFAULT 10 CHECK (compression_rounds > 0),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS roles (
    id INT PRIMARY KEY,
    code VARCHAR(16) NOT NULL UNIQUE,
    name VARCHAR(32) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS user_roles (
    user_id BIGINT PRIMARY KEY,
    role_id INT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (role_id) REFERENCES roles(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO roles(id,code,name) SELECT 1,'USER','普通用户' WHERE NOT EXISTS (SELECT 1 FROM roles WHERE id=1);
INSERT INTO roles(id,code,name) SELECT 2,'ADMIN','管理员' WHERE NOT EXISTS (SELECT 1 FROM roles WHERE id=2);
INSERT INTO roles(id,code,name) SELECT 3,'MEMBER','会员用户' WHERE NOT EXISTS (SELECT 1 FROM roles WHERE id=3);

INSERT INTO user_roles(user_id,role_id)
SELECT u.id,r.id FROM users u JOIN roles r ON r.code=u.role
WHERE NOT EXISTS (SELECT 1 FROM user_roles ur WHERE ur.user_id=u.id);

CREATE TABLE IF NOT EXISTS user_ai_profiles (
    user_id BIGINT NOT NULL,
    provider VARCHAR(32) NOT NULL,
    model VARCHAR(128) NOT NULL,
    api_key VARCHAR(2048),
    selected INT DEFAULT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY(user_id, provider),
    UNIQUE (user_id, selected),
    CHECK (selected IS NULL OR selected=1),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS furniture_items (
    item_id BIGINT PRIMARY KEY,
    furniture_id BIGINT NOT NULL,
    INDEX idx_furniture_items (furniture_id),
    FOREIGN KEY (item_id) REFERENCES items(id) ON DELETE CASCADE,
    FOREIGN KEY (furniture_id) REFERENCES floor_plan_elements(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS assistant_sessions (
    id CHAR(36) PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    provider VARCHAR(32) NOT NULL,
    title VARCHAR(160) NOT NULL DEFAULT '',
    turns LONGTEXT NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_chat_owner (owner_id, provider, updated_at),
    FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS assistant_facts (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    owner_id BIGINT NOT NULL,
    provider VARCHAR(32) NOT NULL,
    is_manual BOOLEAN NOT NULL DEFAULT FALSE,
    session_id CHAR(36),
    turn_no INT NOT NULL,
    inventory BOOLEAN NOT NULL,
    state VARCHAR(16) NOT NULL,
    category VARCHAR(16) NOT NULL DEFAULT '',
    subject VARCHAR(80) NOT NULL DEFAULT '',
    fact VARCHAR(320) NOT NULL DEFAULT '',
    source_time TIMESTAMP(6) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    UNIQUE (session_id,turn_no),
    INDEX idx_fact_work (state,id),
    INDEX idx_fact_owner (owner_id,provider,state),
    INDEX idx_fact_recent (owner_id,provider,state,source_time,id),
    INDEX idx_fact_subject (owner_id,provider,category,subject,source_time,turn_no,id),
    FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (session_id) REFERENCES assistant_sessions(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS assistant_task_models (
    user_id BIGINT NOT NULL,
    provider VARCHAR(32) NOT NULL,
    summary_model VARCHAR(128) NOT NULL,
    inventory_model VARCHAR(128) NOT NULL,
    fact_model VARCHAR(128) NOT NULL,
    embed_model VARCHAR(128) NOT NULL,
    PRIMARY KEY (user_id,provider),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS assistant_fact_routes (
    fact_id BIGINT PRIMARY KEY,
    model VARCHAR(128) NOT NULL,
    FOREIGN KEY (fact_id) REFERENCES assistant_facts(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS assistant_memory_services (
    user_id BIGINT NOT NULL,
    provider VARCHAR(32) NOT NULL,
    task_kind VARCHAR(8) NOT NULL,
    protocol VARCHAR(16) NOT NULL,
    base_url VARCHAR(512) NOT NULL,
    model VARCHAR(128) NOT NULL,
    secret VARCHAR(2048),
    route_id CHAR(36) NOT NULL,
    PRIMARY KEY (user_id,provider,task_kind),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS assistant_context_settings (
    user_id BIGINT NOT NULL,
    provider VARCHAR(32) NOT NULL,
    min_score DECIMAL(5,4) NOT NULL,
    top_k INT NOT NULL,
    memory_pct INT NOT NULL,
    summary_pct INT NOT NULL,
    reply_pct INT NOT NULL,
    PRIMARY KEY(user_id,provider),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS assistant_prompts (
    user_id BIGINT NOT NULL,
    provider VARCHAR(32) NOT NULL,
    revision BIGINT NOT NULL,
    chat TEXT,
    stock TEXT,
    summary_text TEXT,
    fact TEXT,
    PRIMARY KEY (user_id,provider),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS assistant_prompt_books (
    user_id BIGINT NOT NULL,
    provider VARCHAR(32) NOT NULL,
    body LONGTEXT NOT NULL,
    PRIMARY KEY (user_id,provider),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS assistant_prompt_bindings (
    session_id CHAR(36) PRIMARY KEY,
    preset_id VARCHAR(48) NOT NULL,
    FOREIGN KEY (session_id) REFERENCES assistant_sessions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS reminders (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    owner_id BIGINT NOT NULL,
    content VARCHAR(300) NOT NULL,
    remind_at DATETIME NULL,
    INDEX idx_reminders_owner_time (owner_id,remind_at),
    FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS plugin_settings (
    owner_id BIGINT NOT NULL,
    plugin_id VARCHAR(48) NOT NULL,
    enabled BOOLEAN NOT NULL,
    topics VARCHAR(512) NOT NULL,
    PRIMARY KEY (owner_id,plugin_id),
    FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS plugin_preferences (
    owner_id BIGINT NOT NULL,
    plugin_id VARCHAR(48) NOT NULL,
    permissions VARCHAR(512) NOT NULL,
    options_json TEXT NOT NULL,
    revision BIGINT NOT NULL,
    PRIMARY KEY (owner_id,plugin_id),
    FOREIGN KEY (owner_id,plugin_id) REFERENCES plugin_settings(owner_id,plugin_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS plugin_runs (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    owner_id BIGINT NOT NULL,
    plugin_id VARCHAR(48) NOT NULL,
    event_kind VARCHAR(64) NOT NULL,
    affected INT NOT NULL,
    succeeded BOOLEAN NOT NULL,
    recorded_ms BIGINT NOT NULL,
    INDEX idx_plugin_runs (owner_id,plugin_id,id),
    FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS plugin_activity (
    owner_id BIGINT NOT NULL,
    topic VARCHAR(48) NOT NULL,
    affected BIGINT NOT NULL,
    PRIMARY KEY (owner_id,topic),
    FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS assistant_turns (
    session_id CHAR(36) NOT NULL,
    turn_no INT NOT NULL,
    body LONGTEXT NOT NULL,
    PRIMARY KEY (session_id,turn_no),
    FOREIGN KEY (session_id) REFERENCES assistant_sessions(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS plugin_jobs (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    owner_id BIGINT NOT NULL,
    plugin_id VARCHAR(48) NOT NULL,
    event_kind VARCHAR(64) NOT NULL,
    affected INT NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    available_ms BIGINT NOT NULL,
    INDEX idx_plugin_ready (available_ms,id),
    FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS user_profiles (
    user_id BIGINT PRIMARY KEY,
    nickname VARCHAR(32) NOT NULL,
    avatar VARCHAR(128),
    interests TEXT NOT NULL,
    version BIGINT NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Family IDs are immutable home keys, compatible with existing inventory owner_id.
CREATE TABLE IF NOT EXISTS families (
    stock_revision BIGINT NOT NULL DEFAULT 0,
    location_revision BIGINT NOT NULL DEFAULT 0,
    id BIGINT PRIMARY KEY,
    name VARCHAR(48) NOT NULL DEFAULT '我的家',
    FOREIGN KEY (id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS family_members (
    user_id BIGINT PRIMARY KEY,
    family_id BIGINT NOT NULL,
    permission VARCHAR(12) NOT NULL,
    INDEX idx_family_members (family_id,user_id),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (family_id) REFERENCES families(id),
    CHECK (permission IN ('OWNER','MANAGER','MEMBER','GUEST'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS family_invitations (
    id VARCHAR(36) PRIMARY KEY,
    family_id BIGINT NOT NULL,
    inviter_id BIGINT NOT NULL,
    invitee_id BIGINT NOT NULL,
    permission VARCHAR(12) NOT NULL,
    expires_at BIGINT NOT NULL,
    UNIQUE (family_id,invitee_id),
    INDEX idx_invite_expiry (expires_at,id),
    INDEX idx_family_inbox (invitee_id,expires_at),
    FOREIGN KEY (family_id) REFERENCES families(id) ON DELETE CASCADE,
    FOREIGN KEY (inviter_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (invitee_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS family_audit_enabled (
    family_id BIGINT PRIMARY KEY,
    FOREIGN KEY (family_id) REFERENCES families(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS family_audit (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    family_id BIGINT NOT NULL,
    actor_id BIGINT NOT NULL,
    username VARCHAR(64) NOT NULL,
    happened_at BIGINT NOT NULL,
    topic VARCHAR(16) NOT NULL,
    kind VARCHAR(24) NOT NULL,
    old_state TEXT,
    new_state TEXT,
    INDEX audit_recent (family_id,id),
    INDEX audit_topic (family_id,topic,id),
    INDEX audit_actor (family_id,username,id),
    FOREIGN KEY (family_id) REFERENCES families(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS assistant_vision (
    user_id BIGINT PRIMARY KEY,
    revision BIGINT NOT NULL,
    protocol VARCHAR(16) NOT NULL,
    destination VARCHAR(512) NOT NULL,
    model VARCHAR(128) NOT NULL,
    secret VARCHAR(2048),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS inventory_operations (
    family_id BIGINT NOT NULL,
    actor_id BIGINT NOT NULL,
    operation_id VARCHAR(36) NOT NULL,
    fingerprint CHAR(64) NOT NULL,
    result_json MEDIUMTEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    PRIMARY KEY (family_id,actor_id,operation_id),
    INDEX idx_operation_age (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
