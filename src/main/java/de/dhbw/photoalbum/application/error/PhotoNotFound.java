package de.dhbw.photoalbum.application.error;

public final class PhotoNotFound extends RuntimeException {
    public PhotoNotFound(String message) {
        super(message);
    }
}
