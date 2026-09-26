package com.example.fitlink.banner.model;

/**
 * The admin's manual switch. Scheduling (starts_at / ends_at) is separate: an
 * ACTIVE banner outside its window is still hidden. INACTIVE is reversible —
 * deleting a banner removes the row, it is not a third status.
 */
public enum BannerStatus {
    ACTIVE,
    INACTIVE
}
