package com.example.fitlink.qr.model;

/** What a credential settles — mirrors PaymentPurpose, one per thing a client
 *  can buy. Kept explicit rather than inferred from which subject column is
 *  populated, so a query can filter on intent directly. */
public enum QrPurpose { SESSION, CLASS, PACKAGE, MEMBERSHIP }
