package de.dhbw.photoalbum.application.error;

public class StorageError extends RuntimeException {
    public StorageError(String message) {
        super(message);
    }

    public StorageError(String message, Throwable cause) {
        super(message, cause);
    }
}
