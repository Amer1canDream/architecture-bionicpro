package com.bionicpro.auth.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.Instant;

/**
 * Profile pulled from Yandex ID after the user agreed to share it.
 * Persisted so the prosthetics service can use the profile data.
 */
@Data
@Entity
@Table(name = "yandex_profile")
public class YandexProfile {

    @Id
    @Column(name = "keycloak_sub")
    private String keycloakSub;

    @Column(name = "yandex_login")
    private String yandexLogin;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "email")
    private String email;

    @Column(name = "consent_given")
    private boolean consentGiven;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
