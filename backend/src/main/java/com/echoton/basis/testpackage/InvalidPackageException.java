package com.echoton.basis.testpackage;

/** The test package is invalid or incomplete. The message is meant for the operator. */
public class InvalidPackageException extends RuntimeException {

    public InvalidPackageException(String message) {
        super(message);
    }

    public InvalidPackageException(String message, Throwable cause) {
        super(message, cause);
    }
}
