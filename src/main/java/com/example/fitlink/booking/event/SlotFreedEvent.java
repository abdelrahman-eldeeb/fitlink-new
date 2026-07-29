package com.example.fitlink.booking.event;

/** Published when a booking cancellation frees up a coach's AvailabilitySlot.
 *  Kept independent of the waitlist package so booking never depends on
 *  waitlist — waitlist listens for this instead. */
public record SlotFreedEvent(Long availabilitySlotId) {}
