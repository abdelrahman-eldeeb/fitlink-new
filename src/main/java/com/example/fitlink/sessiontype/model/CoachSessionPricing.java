package com.example.fitlink.sessiontype.model;

import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity
@Table(name = "coach_session_pricing")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
@IdClass(CoachSessionPricingId.class)
public class CoachSessionPricing {

    @Id
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @Id
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_type_id", nullable = false)
    private SessionType sessionType;

    @Column(name = "price_egp", nullable = false, precision = 10, scale = 2)
    private BigDecimal priceEgp;
}
