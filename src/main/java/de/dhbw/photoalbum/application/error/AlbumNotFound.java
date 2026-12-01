package de.dhbw.photoalbum.application.error;

public final class AlbumNotFound extends RuntimeException {
    public AlbumNotFound(String message) {
        super(message);
    }
}
