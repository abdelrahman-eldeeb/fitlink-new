package com.example.fitlink.rating.model;

/** US-34 — visibility of a submitted review. New reviews start VISIBLE unless
 *  flagged by ReviewModerationUtil at submission time, in which case they
 *  start PENDING (hidden from public listings until an admin approves them
 *  back to VISIBLE, or REJECTED to keep them hidden permanently). */
public enum ModerationStatus {
    VISIBLE,
    PENDING,
    REJECTED
}
