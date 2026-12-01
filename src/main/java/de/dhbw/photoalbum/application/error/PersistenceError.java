package de.dhbw.photoalbum.application.error;

public final class PersistenceError extends RuntimeException {
    public PersistenceError(String message) {
        super(message);
    }

    public PersistenceError(String message, Throwable cause) {
        super(message, cause);
    }
}
