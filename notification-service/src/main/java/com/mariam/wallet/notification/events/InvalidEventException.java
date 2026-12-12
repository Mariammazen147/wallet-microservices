package com.mariam.wallet.notification.events;

/** The message can never be processed (bad JSON, missing fields). Not retried: sent straight to the DLT. */
public class InvalidEventException extends RuntimeException {

    public InvalidEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
