package com.paymenttracker.user;

import jakarta.persistence.*;

@Entity
@Table(name = "APP_USERS")
public class AppUser {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "app_user_seq")
    @SequenceGenerator(name = "app_user_seq", sequenceName = "APP_USER_SEQ", allocationSize = 1)
    private Long id;

    @Column(name = "USERNAME", nullable = false, length = 80, unique = true)
    private String username;

    @Column(name = "PASSWORD_HASH", nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "TEAM_NAME", length = 10)
    private Team team;

    @Column(name = "ROLE_NAME", nullable = false, length = 10)
    private String role;

    protected AppUser() {}

    public AppUser(String username, String passwordHash, Team team, String role) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.team = team;
        this.role = role;
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public Team getTeam() { return team; }
    public String getRole() { return role; }
}
