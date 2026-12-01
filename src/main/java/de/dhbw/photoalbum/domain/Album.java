package de.dhbw.photoalbum.domain;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Albumzustand und fachliche Invarianten für seine aktiven Fotos. */
public final class Album {
    public static final int MAX_PHOTOS = 10_000;
    private final UUID id;
    private String name;
    private String description;
    private long version;
    private Instant deletedAt;
    private final java.util.Set<UUID> photoIds = new java.util.HashSet<>();
    private final Map<String, Photo> photosByHash = new LinkedHashMap<>();

    public Album(UUID id, String name) {
        this(id, name, null, 0, null, List.of());
    }

    /** Rekonstruiert eine Arbeitskopie mit der zuletzt gespeicherten Version. */
    public Album(UUID id, String name, String description, long version,
                 Instant deletedAt, List<Photo> photos) {
        this.id = Objects.requireNonNull(id, "Album-ID fehlt");
        if (version < 0) {
            throw new ValidationError("Die Albumversion darf nicht negativ sein.");
        }
        this.version = version;
        this.deletedAt = deletedAt;
        this.name = validateName(name);
        validateDescription(description);
        this.description = description;
        for (Photo photo : photos) {
            validateNewPhoto(photo);
            insertPhoto(photo);
        }
    }

    public void rename(String newName) {
        String validatedName = validateName(newName);
        if (name.equals(validatedName)) {
            return;
        }
        advanceVersion();
        name = validatedName;
    }

    private static String validateName(String newName) {
        String trimmedName = newName == null ? "" : newName.strip();
        if (trimmedName.isEmpty() || trimmedName.codePointCount(0, trimmedName.length()) > 50) {
            throw new ValidationError("Der Albumname braucht 1 bis 50 Zeichen und darf nicht nur aus Leerzeichen bestehen.");
        }
        return trimmedName;
    }

    public void checkCanAdd(String hash) {
        Objects.requireNonNull(hash, "Hash fehlt");
        if (photosByHash.containsKey(hash.toLowerCase(java.util.Locale.ROOT))) {
            throw new DuplicatePhoto("Dieses Foto ist bereits im Album.");
        }
        if (photosByHash.size() >= MAX_PHOTOS) {
            throw new AlbumFull("Ein Album darf höchstens 10.000 Fotos enthalten.");
        }
    }

    public void addPhoto(Photo photo) {
        validateNewPhoto(photo);
        advanceVersion();
        insertPhoto(photo);
    }

    private void validateNewPhoto(Photo photo) {
        Objects.requireNonNull(photo, "Foto fehlt");
        checkCanAdd(photo.hash());
        if (photoIds.contains(photo.id())) {
            throw new ValidationError("Foto-ID bereits im Album.");
        }
    }

    private void insertPhoto(Photo photo) {
        photosByHash.put(photo.hash(), photo);
        photoIds.add(photo.id());
    }

    public void editDescription(String description) {
        validateDescription(description);
        if (Objects.equals(this.description, description)) {
            return;
        }
        advanceVersion();
        this.description = description;
    }

    private static void validateDescription(String description) {
        if (description != null && description.codePointCount(0, description.length()) > 500) {
            throw new ValidationError("Die Albumbeschreibung darf höchstens 500 Zeichen enthalten.");
        }
    }

    public Photo removePhoto(UUID photoId) {
        Photo photo = findPhoto(photoId);
        advanceVersion();
        photosByHash.remove(photo.hash());
        photoIds.remove(photo.id());
        return photo;
    }

    public Photo editPhotoMetadata(UUID photoId, String title, String description) {
        Photo current = findPhoto(photoId);
        Photo updated = current.editMetadata(title, description);
        if (current.title().equals(updated.title())
                && Objects.equals(current.description(), updated.description())) {
            return current;
        }
        advanceVersion();
        photosByHash.put(updated.hash(), updated);
        return updated;
    }

    private Photo findPhoto(UUID photoId) {
        return photosByHash.values().stream()
                .filter(candidate -> candidate.id().equals(photoId))
                .findFirst()
                .orElseThrow(() -> new ValidationError("Das Foto ist nicht im Album."));
    }

    public void sort(SortOrder order) {
        Comparator<Photo> comparator = switch (order) {
            case NEWEST_FIRST -> Comparator.comparing(Photo::capturedAt).reversed();
            case ALPHABETICAL -> Comparator.comparing(Photo::title, String.CASE_INSENSITIVE_ORDER);
        };
        List<Photo> sorted = photosByHash.values().stream()
                .sorted(comparator.thenComparing(Photo::id))
                .toList();
        if (sorted.equals(photos())) {
            return;
        }
        advanceVersion();
        photosByHash.clear();
        for (Photo photo : sorted) {
            photosByHash.put(photo.hash(), photo);
        }
    }

    public void markAsDeleted(Instant at, long expectedVersion) {
        if (version != expectedVersion) {
            throw new VersionConflict("Das Album wurde geändert. Bitte bestätige das Löschen erneut.");
        }
        if (deletedAt != null) {
            throw new ValidationError("Das Album ist bereits als gelöscht markiert.");
        }
        if (at == null) {
            throw new ValidationError("Löschzeitpunkt fehlt.");
        }
        advanceVersion();
        deletedAt = at;
    }

    public void restore() {
        if (deletedAt == null) {
            throw new ValidationError("Das Album ist nicht als gelöscht markiert.");
        }
        advanceVersion();
        deletedAt = null;
    }

    private void advanceVersion() {
        version = Math.incrementExact(version);
    }

    public UUID id() { return id; }
    public String name() { return name; }
    public String description() { return description; }
    public long version() { return version; }
    public Instant deletedAt() { return deletedAt; }
    public int photoCount() { return photosByHash.size(); }
    public List<Photo> photos() { return List.copyOf(photosByHash.values()); }
}
