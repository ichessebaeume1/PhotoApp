package de.dhbw.photoalbum.domain;

public final class ValidationError extends RuntimeException {
    public ValidationError(String message) {
        super(message);
    }
}
