-- phase_ar — session and class QR codes live until the session or class ends
--
-- Owner decision, 2026-09-12 (HANDOFF §0.0). Code change: QrCredentialService
-- issueForBooking / issueForClass now set expires_at to the session's or the
-- class's end instead of purchase + fitlink.qr.ttl-seconds.settlement (900s).
--
-- Data only: no schema change, so the baseline is untouched.
--
-- Every code issued before the change expired fifteen minutes after purchase,
-- so each unscanned code for a session or class still ahead is dead, and
-- nothing lets the client get another. This gives each one the lifetime the new
-- rule would have given it. Only ACTIVE codes (USED stays spent, REVOKED stays
-- revoked), only bookings still CONFIRMED and places still REGISTERED, and only
-- where the session or class has not ended yet.
--
-- Times are stored without a zone and mean Africa/Cairo (§6z), so the
-- comparison is pinned to it rather than to whatever the psql session uses.

BEGIN;

SET LOCAL TIME ZONE 'Africa/Cairo';

UPDATE qr_credentials q
   SET expires_at = b.scheduled_end
  FROM bookings b
 WHERE q.booking_id = b.id
   AND q.purpose = 'SESSION'
   AND q.status = 'ACTIVE'
   AND b.status = 'CONFIRMED'
   AND b.scheduled_end > LOCALTIMESTAMP;

UPDATE qr_credentials q
   SET expires_at = s.class_date + s.end_time
  FROM class_registrations r
  JOIN class_schedules s ON s.id = r.class_schedule_id
 WHERE q.class_registration_id = r.id
   AND q.purpose = 'CLASS'
   AND q.status = 'ACTIVE'
   AND r.status = 'REGISTERED'
   AND s.class_date + s.end_time > LOCALTIMESTAMP;

COMMIT;
