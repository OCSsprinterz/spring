package com.open.spring.mvc.groups;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * Creates group_chat_email_subscription for databases managed with ddl-auto=none.
 * The SQL is unquoted lowercase so one statement works on both SQLite and MySQL;
 * only the auto-increment id and timestamp type differ.
 */
@Component
@RequiredArgsConstructor
public class GroupChatEmailSubscriptionTableInitializer {

    static final String TABLE = "group_chat_email_subscription";

    private static final Logger logger =
            LoggerFactory.getLogger(GroupChatEmailSubscriptionTableInitializer.class);

    private final JdbcTemplate jdbcTemplate;

    @Bean
    public ApplicationRunner migrateGroupChatEmailSubscriptions() {
        return args -> initialize();
    }

    void initialize() {
        boolean mySql = isMySql();
        String idColumn = mySql
                ? "id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY"
                : "id INTEGER PRIMARY KEY AUTOINCREMENT";
        String timestamp = mySql ? "DATETIME(6)" : "TIMESTAMP";
        try {
            jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS " + TABLE + " ("
                    + idColumn + ", "
                    + "group_id BIGINT NOT NULL, "
                    + "person_id BIGINT NOT NULL, "
                    + "token VARCHAR(64) NOT NULL, "
                    + "enabled BOOLEAN NOT NULL DEFAULT TRUE, "
                    + "created_at " + timestamp + " NULL, "
                    + "updated_at " + timestamp + " NULL, "
                    + "UNIQUE (group_id, person_id), "
                    + "UNIQUE (token))");
        } catch (DataAccessException e) {
            // The rest of Spring keeps running; chat still works without email subscriptions.
            logger.error("Could not create the {} table, so group-chat emails won't work: {}",
                    TABLE, e.getMessage());
        }
    }

    private boolean isMySql() {
        try {
            String product = jdbcTemplate.execute(
                    (ConnectionCallback<String>) connection -> connection.getMetaData().getDatabaseProductName());
            String name = product == null ? "" : product.toLowerCase();
            return name.contains("mysql") || name.contains("mariadb");
        } catch (DataAccessException e) {
            return false;
        }
    }
}
