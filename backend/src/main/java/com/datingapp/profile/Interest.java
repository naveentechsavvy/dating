package com.datingapp.profile;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Catalog entry (read-only here; seeded by Flyway and managed by admins later). */
@Entity
@Table(name = "interests")
class Interest {

    @Id
    private Long id;

    private String name;
    private String category;
    private boolean active;

    protected Interest() {
    }

    Long getId() {
        return id;
    }

    String getName() {
        return name;
    }

    String getCategory() {
        return category;
    }

    boolean isActive() {
        return active;
    }
}
