package de.dhbw.photoalbum.domain;

import java.text.Normalizer;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Fotoidentität und bearbeitbare Metadaten. */
public final class Photo {
    private final UUID id;
    private final String hash;
    private final String storageRef;
    private final Instant capturedAt;
    private final String title;
    private final String description;

    public Photo(UUID id, String hash, String storageRef, Instant capturedAt, String title) {
        this(id, hash, storageRef, capturedAt, title, null);
    }

    public Photo(UUID id, String hash, String storageRef, Instant capturedAt,
                 String title, String description) {
        this.id = Objects.requireNonNull(id, "Foto-ID fehlt");
        if (hash == null || !hash.matches("[0-9a-fA-F]{64}")) {
            throw new ValidationError("Ungültiger SHA-256-Hash");
        }
        this.hash = hash.toLowerCase(java.util.Locale.ROOT);
        if (storageRef == null || storageRef.isBlank()) {
            throw new ValidationError("Ablagereferenz fehlt");
        }
        this.storageRef = storageRef;
        this.capturedAt = Objects.requireNonNull(capturedAt, "Fotodatum fehlt");
        this.title = validateAndNormalizeTitle(title);
        if (description != null && description.codePointCount(0, description.length()) > 500) {
            throw new ValidationError("Die Fotobeschreibung darf höchstens 500 Zeichen enthalten.");
        }
        this.description = description;
    }

    public static String validateAndNormalizeTitle(String title) {
        String normalized = title == null ? "" : Normalizer.normalize(title.strip(), Normalizer.Form.NFC);
        if (normalized.isEmpty() || normalized.codePointCount(0, normalized.length()) > 100) {
            throw new ValidationError("Der Fototitel braucht 1 bis 100 Zeichen.");
        }
        return normalized;
    }

    public Photo editMetadata(String title, String description) {
        return new Photo(id, hash, storageRef, capturedAt, title, description);
    }

    public UUID id() { return id; }
    public String hash() { return hash; }
    public String storageRef() { return storageRef; }
    public Instant capturedAt() { return capturedAt; }
    public String title() { return title; }
    public String description() { return description; }
}
