\getenv app_password HK_VECTOR_PASSWORD
CREATE ROLE hk_vector LOGIN PASSWORD :'app_password';
CREATE EXTENSION IF NOT EXISTS vector;
CREATE TABLE chat_vectors (
    owner_id bigint NOT NULL,
    provider varchar(32) NOT NULL,
    session_id varchar(36) NOT NULL,
    turn_no integer NOT NULL,
    digest varchar(64) NOT NULL,
    embedding vector NOT NULL,
    PRIMARY KEY(owner_id,provider,session_id,turn_no)
);
GRANT SELECT, INSERT, UPDATE, DELETE ON chat_vectors TO hk_vector;
