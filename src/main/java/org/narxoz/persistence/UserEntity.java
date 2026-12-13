package org.narxoz.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One row of app_user, the table V2__create_app_user.sql created. Never leaves persistence. */
@Entity
@Table(name = "app_user")
public class UserEntity {

    @Id
    private UUID id; // chosen by the service, no @GeneratedValue

    @Column(nullable = false, unique = true)
    private String username;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private String role;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt; // DEFAULT now() in PostgreSQL

    protected UserEntity() {
        // for Hibernate
    }

    public UserEntity(UUID id, String username, String passwordHash, String role) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
        this.role = role;
    }

    public UUID getId() { return id; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public String getRole() { return role; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
