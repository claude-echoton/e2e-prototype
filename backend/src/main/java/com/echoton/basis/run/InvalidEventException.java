package com.echoton.basis.run;

/** A line or body violates the event format of the interface. */
public class InvalidEventException extends RuntimeException {
    public InvalidEventException(String message) {
        super(message);
    }
}
