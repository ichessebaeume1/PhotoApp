package de.dhbw.photoalbum.application;

import java.time.Instant;
import java.util.UUID;

/** Ein Eintrag im Papierkorb mit eigener Identität und Ablaufzeit. */
public record TrashEntry(UUID id, UUID albumId, UUID photoId, String title,
                         Instant deletedAt, Instant expiresAt) {
    /** Bei einem gelöschten Album gibt es keine einzelne Foto-ID. */
    public boolean isAlbum() {
        return photoId == null;
    }
}
