package com.example.fitlink.messaging.model;

/** What a message carries. TEXT only for now — the column exists so an
 *  attachment or a system line can be added later without reshaping the table
 *  (ck_pkg_msg_type must be widened in the same change). */
public enum MessageType {
    TEXT
}
