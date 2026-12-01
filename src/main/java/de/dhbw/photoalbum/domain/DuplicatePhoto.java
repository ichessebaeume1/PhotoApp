package de.dhbw.photoalbum.domain;

public final class DuplicatePhoto extends RuntimeException {
    public DuplicatePhoto(String message) {
        super(message);
    }
}
