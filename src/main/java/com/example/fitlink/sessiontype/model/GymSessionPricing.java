package com.example.fitlink.sessiontype.model;

import com.example.fitlink.gym.model.Gym;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity
@Table(name = "gym_session_pricing")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
@IdClass(GymSessionPricingId.class)
public class GymSessionPricing {

    @Id
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id", nullable = false)
    private Gym gym;

    @Id
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_type_id", nullable = false)
    private SessionType sessionType;

    @Column(name = "price_egp", nullable = false, precision = 10, scale = 2)
    private BigDecimal priceEgp;
}
