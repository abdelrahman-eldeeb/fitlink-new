package com.example.fitlink.fitness.service;

import com.example.fitlink.common.exception.ConflictException;

/** The provider account a user just authorised is linked to another FitLink
 *  account. Its own type so the callback can say so without parsing text. */
public class AccountAlreadyLinkedException extends ConflictException {
    public AccountAlreadyLinkedException(String message) {
        super(message);
    }
}
