package com.example.fitlink.sessiontype.model;

import java.io.Serializable;
import java.util.Objects;

public class CoachSessionPricingId implements Serializable {
    private Long coach;
    private Long sessionType;

    public CoachSessionPricingId() {}
    public CoachSessionPricingId(Long coach, Long sessionType) {
        this.coach = coach;
        this.sessionType = sessionType;
    }

    @Override public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CoachSessionPricingId that)) return false;
        return Objects.equals(coach, that.coach) && Objects.equals(sessionType, that.sessionType);
    }
    @Override public int hashCode() { return Objects.hash(coach, sessionType); }
}
