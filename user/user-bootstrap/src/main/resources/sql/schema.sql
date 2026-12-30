CREATE TABLE IF NOT EXISTS `user`.`user` (
    id BIGINT NOT NULL,
    public_id BINARY(16) NOT NULL,
    sub VARCHAR(255),
    nickname VARCHAR(255),
    email VARCHAR(255) NOT NULL,
    password VARCHAR(255),
    PRIMARY KEY (id),
    UNIQUE KEY `uk_user_public_id` (public_id),
    UNIQUE KEY `uk_user_email` (email),
    UNIQUE KEY `uk_user_nickname` (nickname),
    created_at TIMESTAMP(3) DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)
);

CREATE TABLE IF NOT EXISTS `user`.`user_role` (
    user_id BIGINT NOT NULL,
    role VARCHAR(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    granted_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (user_id, role),
    CONSTRAINT `fk_user_role_user_id` FOREIGN KEY (user_id) REFERENCES `user`.`user`(id) ON DELETE CASCADE,
    CONSTRAINT `ck_user_role_role` CHECK (role IN ('USER', 'ADMIN'))
);
