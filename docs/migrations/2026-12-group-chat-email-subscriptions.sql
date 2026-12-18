-- Group-chat email subscriptions: one row per member per group.
-- spring.jpa.hibernate.ddl-auto=none, so GroupChatEmailSubscriptionTableInitializer creates
-- this table at startup; this file is for adding it by hand.
-- SQLite:
CREATE TABLE IF NOT EXISTS group_chat_email_subscription (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    group_id BIGINT NOT NULL,
    person_id BIGINT NOT NULL,
    token VARCHAR(64) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NULL,
    updated_at TIMESTAMP NULL,
    UNIQUE (group_id, person_id),
    UNIQUE (token)
);
-- MySQL equivalent (production, if it runs MySQL):
-- CREATE TABLE IF NOT EXISTS group_chat_email_subscription (
--     id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
--     group_id BIGINT NOT NULL,
--     person_id BIGINT NOT NULL,
--     token VARCHAR(64) NOT NULL,
--     enabled BOOLEAN NOT NULL DEFAULT TRUE,
--     created_at DATETIME(6) NULL,
--     updated_at DATETIME(6) NULL,
--     UNIQUE (group_id, person_id),
--     UNIQUE (token)
-- );
