package de.dhbw.photoalbum.domain;

import java.text.Normalizer;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/** Fotoidentität und bearbeitbare Metadaten. */
public final class Photo {
    private final UUID id;
    private final String hash;
    private final String storageRef;
    private final String previewRef;
    private final Instant capturedAt;
    private final String title;
    private final String description;

    public Photo(UUID id, String hash, String storageRef, Instant capturedAt, String title) {
        this(id, hash, storageRef, capturedAt, title, null);
    }

    public Photo(UUID id, String hash, String storageRef, Instant capturedAt,
                 String title, String description) {
        this(id, hash, storageRef, capturedAt, title, description, null);
    }

    public Photo(UUID id, String hash, String storageRef, Instant capturedAt,
                 String title, String description, String previewRef) {
        this.id = Objects.requireNonNull(id, "Foto-ID fehlt");
        this.hash = validateAndNormalizeHash(hash);
        if (storageRef == null || storageRef.isBlank()) {
            throw new ValidationError("Ablagereferenz fehlt");
        }
        this.storageRef = storageRef;
        if (previewRef != null && previewRef.isBlank()) {
            throw new ValidationError("Vorschaureferenz darf nicht leer sein.");
        }
        this.previewRef = previewRef;
        this.capturedAt = Objects.requireNonNull(capturedAt, "Fotodatum fehlt");
        this.title = validateAndNormalizeTitle(title);
        this.description = validateAndNormalizeDescription(description);
    }

    public static String validateAndNormalizeHash(String hash) {
        if (hash == null || !hash.matches("[0-9a-fA-F]{64}")) {
            throw new ValidationError("Ungültiger SHA-256-Hash.");
        }
        return hash.toLowerCase(Locale.ROOT);
    }

    public static String validateAndNormalizeTitle(String title) {
        String normalized = title == null ? "" : Normalizer.normalize(title.strip(), Normalizer.Form.NFC);
        if (normalized.isEmpty() || normalized.codePointCount(0, normalized.length()) > 100) {
            throw new ValidationError("Der Fototitel braucht 1 bis 100 Zeichen.");
        }
        return normalized;
    }

    public static String validateAndNormalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String normalized = Normalizer.normalize(description, Normalizer.Form.NFC);
        if (normalized.codePointCount(0, normalized.length()) > 500) {
            throw new ValidationError("Die Fotobeschreibung darf höchstens 500 Zeichen enthalten.");
        }
        return normalized;
    }

    public Photo editMetadata(String title, String description) {
        return new Photo(id, hash, storageRef, capturedAt, title, description, previewRef);
    }

    public UUID id() { return id; }
    public String hash() { return hash; }
    public String storageRef() { return storageRef; }
    public String previewRef() { return previewRef; }
    public Instant capturedAt() { return capturedAt; }
    public String title() { return title; }
    public String description() { return description; }
}
