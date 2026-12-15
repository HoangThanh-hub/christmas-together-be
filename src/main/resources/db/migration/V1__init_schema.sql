CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NULL,
    display_name VARCHAR(100) NOT NULL,
    avatar_url VARCHAR(500) NULL,
    email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    google_id VARCHAR(255) NULL,
    google_linked_at TIMESTAMP NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    role VARCHAR(20) NOT NULL DEFAULT 'USER',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT uk_users_google_id UNIQUE (google_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE refresh_tokens (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(255) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_refresh_tokens_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE shared_trees (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(50) NOT NULL,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(500) NULL,
    sync_version BIGINT NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_shared_trees_code UNIQUE (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ornaments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tree_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    design_mode VARCHAR(20) NOT NULL,
    preset_code VARCHAR(50) NULL,
    primary_color VARCHAR(20) NOT NULL,
    accent_color VARCHAR(20) NULL,
    pattern VARCHAR(50) NULL,
    material_type VARCHAR(20) NOT NULL DEFAULT 'GLOSSY',
    message VARCHAR(300) NULL,
    position_x DOUBLE NOT NULL,
    position_y DOUBLE NOT NULL,
    position_z DOUBLE NOT NULL,
    normal_x DOUBLE NOT NULL,
    normal_y DOUBLE NOT NULL,
    normal_z DOUBLE NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_ornaments_tree FOREIGN KEY (tree_id) REFERENCES shared_trees (id) ON DELETE CASCADE,
    CONSTRAINT fk_ornaments_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_ornaments_tree_created (tree_id, created_at),
    INDEX idx_ornaments_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE photos (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tree_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    usage_type VARCHAR(20) NOT NULL DEFAULT 'GARLAND',
    image_url VARCHAR(1000) NOT NULL,
    storage_key VARCHAR(500) NOT NULL,
    caption VARCHAR(300) NULL,
    mime_type VARCHAR(100) NOT NULL,
    file_size BIGINT NOT NULL,
    width INT NULL,
    height INT NULL,
    display_order INT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_photos_storage_key UNIQUE (storage_key),
    CONSTRAINT fk_photos_tree FOREIGN KEY (tree_id) REFERENCES shared_trees (id) ON DELETE CASCADE,
    CONSTRAINT fk_photos_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_photos_tree_usage_created (tree_id, usage_type, created_at),
    INDEX idx_photos_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE greeting_cards (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tree_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    photo_id BIGINT NULL,
    template_code VARCHAR(50) NOT NULL,
    title VARCHAR(120) NULL,
    content TEXT NOT NULL,
    sender_name VARCHAR(100) NULL,
    position_x DOUBLE NOT NULL,
    position_y DOUBLE NOT NULL,
    position_z DOUBLE NOT NULL,
    normal_x DOUBLE NOT NULL,
    normal_y DOUBLE NOT NULL,
    normal_z DOUBLE NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_greeting_cards_photo UNIQUE (photo_id),
    CONSTRAINT fk_greeting_cards_tree FOREIGN KEY (tree_id) REFERENCES shared_trees (id) ON DELETE CASCADE,
    CONSTRAINT fk_greeting_cards_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_greeting_cards_photo FOREIGN KEY (photo_id) REFERENCES photos (id) ON DELETE SET NULL,
    INDEX idx_cards_tree_created (tree_id, created_at),
    INDEX idx_cards_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO shared_trees (code, name, description, sync_version, is_active)
VALUES (
    'MAIN_TREE',
    'Christmas Together Community Tree',
    'Cây thông Giáng sinh cộng đồng duy nhất của Christmas Together.',
    0,
    TRUE
);
