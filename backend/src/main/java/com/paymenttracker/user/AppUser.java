package com.paymenttracker.user;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "APP_USERS")
public class AppUser {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "app_user_seq")
    @SequenceGenerator(name = "app_user_seq", sequenceName = "APP_USER_SEQ", allocationSize = 1)
    private Long id;

    @Column(name = "USERNAME", nullable = false, length = 80, unique = true)
    private String pfNumber;

    @Column(name = "PASSWORD_HASH", nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "TEAM_NAME", length = 10)
    private Team team;

    @Column(name = "ROLE_NAME", nullable = false, length = 10)
    private String role;

    @Column(name = "ACTIVE")
    private Boolean active = true;

    @Column(name = "CREATED_AT", updatable = false)
    private Instant createdAt;

    @Column(name = "UPDATED_AT")
    private Instant updatedAt;

    protected AppUser() {}

    public AppUser(String pfNumber, String passwordHash, Team team, String role) {
        this.pfNumber = pfNumber;
        this.passwordHash = passwordHash;
        this.team = team;
        this.role = role;
        this.active = true;
    }

    public Long getId() { return id; }
    public String getPfNumber() { return pfNumber; }
    public String getPasswordHash() { return passwordHash; }
    public Team getTeam() { return team; }
    public String getRole() { return role; }
    public boolean isActive() { return Boolean.TRUE.equals(active); }

    public void updatePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    @PrePersist
    void setCreationTimestamps() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void setUpdatedTimestamp() {
        updatedAt = Instant.now();
    }

    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
