package de.dhbw.photoalbum.application;

import de.dhbw.photoalbum.domain.Photo;
import java.time.Instant;
import java.util.UUID;

public record StoredPhoto(UUID id, String storageRef, String previewRef, Instant capturedAt) {
    public Photo toPhoto(String hash, String title) {
        return toPhoto(hash, title, null);
    }

    public Photo toPhoto(String hash, String title, String description) {
        return new Photo(id, hash, storageRef, capturedAt, title, description, previewRef);
    }
}
