package de.dhbw.photoalbum.domain;

public final class VersionConflict extends RuntimeException {
    public VersionConflict(String message) {
        super(message);
    }
}
