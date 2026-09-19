package com.example.fitlink.schedule.service;

public interface ClassRegistrationService {

    /** US-08 — registering decrements ClassSchedule.availableSlots. promoCode is
     *  optional (US-17); clientMembershipId is set only when the client is using a
     *  class-covering membership, in which case it overrides paymentMethod. */
    void register(Long classScheduleId, Long clientProfileId, String promoCode,
                  String paymentMethod, Long clientMembershipId);

    /** Cancelling restores the slot. */
    void cancel(Long classScheduleId, Long clientProfileId);

    /** US-13b — server-verified attendance, gates gym rating eligibility. */
    void markAttended(Long classScheduleId, Long clientProfileId);

    /** The coach teaching the class marks a place attended (owner, 2026-09-19):
     *  only the class's current coach, and only from its start until the
     *  auto-completion grace after its end. */
    void markAttendedAsCoach(Long classScheduleId, Long clientProfileId, Long coachUserId);

    /** The gym marks one place attended (owner, 2026-09-19): only once the
     *  class has ended, and then at any time. */
    void markAttendedAsGym(Long classScheduleId, Long clientProfileId);

    /** Gym-side "mark as completed" — bulk-attends every still-REGISTERED
     *  registrant for the class in one action, mirroring a coach completing
     *  a single booking. Only once the class has ended, like markAttendedAsGym. */
    void markAllAttendedForClass(Long classScheduleId, Long gymId);
}
