package com.tutorbridge.config.migration;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Locale;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Flyway V2 Java migration seeding the single ADMIN account from environment configuration using BCrypt(12).
 */
@Component
public class V2__SeedAdmin extends BaseJavaMigration {

    private final PasswordEncoder passwordEncoder;
    private final String adminEmail;
    private final String adminPassword;

    public V2__SeedAdmin(
            PasswordEncoder passwordEncoder,
            @Value("${app.admin.email}") String adminEmail,
            @Value("${app.admin.password}") String adminPassword) {
        this.passwordEncoder = passwordEncoder;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
    }

    @Override
    public void migrate(Context context) throws Exception {
        String normalizedEmail = adminEmail.trim().toLowerCase(Locale.ROOT);
        try (PreparedStatement check = context.getConnection()
                .prepareStatement("SELECT 1 FROM users WHERE LOWER(email) = LOWER(?)")) {
            check.setString(1, normalizedEmail);
            try (ResultSet rs = check.executeQuery()) {
                if (rs.next()) {
                    return;
                }
            }
        }

        String passwordHash = passwordEncoder.encode(adminPassword);
        try (PreparedStatement insert = context.getConnection().prepareStatement(
                "INSERT INTO users (name, email, password_hash, phone, role, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, 'ADMIN', 'ACTIVE', NOW(), NOW())")) {
            insert.setString(1, "Platform Admin");
            insert.setString(2, normalizedEmail);
            insert.setString(3, passwordHash);
            insert.setString(4, "01700000000");
            insert.executeUpdate();
        }
    }
}
