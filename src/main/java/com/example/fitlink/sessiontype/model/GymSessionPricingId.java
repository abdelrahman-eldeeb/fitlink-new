package com.example.fitlink.sessiontype.model;

import java.io.Serializable;
import java.util.Objects;

public class GymSessionPricingId implements Serializable {
    private Long gym;
    private Long sessionType;
    public GymSessionPricingId() {}
    public GymSessionPricingId(Long gym, Long sessionType) { this.gym = gym; this.sessionType = sessionType; }
    @Override public boolean equals(Object o) {
        if (!(o instanceof GymSessionPricingId that)) return false;
        return Objects.equals(gym, that.gym) && Objects.equals(sessionType, that.sessionType);
    }
    @Override public int hashCode() { return Objects.hash(gym, sessionType); }
}
