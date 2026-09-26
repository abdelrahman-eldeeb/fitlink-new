package com.example.fitlink.messaging.model;

/** Which side of a package conversation wrote a message. Derived from the
 *  signed-in account on every send, never taken from the request. */
public enum SenderRole {
    CLIENT, COACH
}
