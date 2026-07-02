package com.example.fitlink.sessiontype.model;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "session_types")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SessionType {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private SessionCategory category;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
}
