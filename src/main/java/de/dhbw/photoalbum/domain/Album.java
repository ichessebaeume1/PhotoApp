package de.dhbw.photoalbum.domain;

import java.text.Normalizer;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Albumzustand und fachliche Invarianten für seine aktiven Fotos. */
public final class Album {
    public static final int MAX_PHOTOS = 100;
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
        this.name = validateAndNormalizeName(name);
        this.description = validateAndNormalizeDescription(description);
        for (Photo photo : photos) {
            validatePersistedPhoto(photo);
            insertPhoto(photo);
        }
    }

    public void rename(String newName) {
        ensureActive();
        String validatedName = validateAndNormalizeName(newName);
        if (name.equals(validatedName)) {
            return;
        }
        advanceVersion();
        name = validatedName;
    }

    public static String validateAndNormalizeName(String newName) {
        String normalizedName = Normalizer.normalize(
                newName == null ? "" : newName.strip(), Normalizer.Form.NFC);
        if (normalizedName.isEmpty() || normalizedName.codePointCount(0, normalizedName.length()) > 50) {
            throw new ValidationError("Der Albumname braucht 1 bis 50 Zeichen und darf nicht nur aus Leerzeichen bestehen.");
        }
        return normalizedName;
    }

    public void checkCanAdd(String hash) {
        ensureActive();
        String validatedHash = Photo.validateAndNormalizeHash(hash);
        if (photosByHash.containsKey(validatedHash)) {
            throw new DuplicatePhoto("Dieses Foto ist bereits im Album.");
        }
        if (photosByHash.size() >= MAX_PHOTOS) {
            throw new AlbumFull("Ein Album darf höchstens 100 Fotos enthalten.");
        }
    }

    public void addPhoto(Photo photo) {
        validateNewPhoto(photo);
        advanceVersion();
        insertPhoto(photo);
    }

    private void validateNewPhoto(Photo photo) {
        if (photo == null) {
            throw new ValidationError("Foto fehlt.");
        }
        checkCanAdd(photo.hash());
        if (photoIds.contains(photo.id())) {
            throw new ValidationError("Foto-ID bereits im Album.");
        }
    }

    private void validatePersistedPhoto(Photo photo) {
        if (photo == null) {
            throw new ValidationError("Foto fehlt.");
        }
        Photo.validateAndNormalizeHash(photo.hash());
        if (photosByHash.containsKey(photo.hash())) {
            throw new DuplicatePhoto("Dieses Foto ist bereits im Album.");
        }
        if (photoIds.contains(photo.id())) {
            throw new ValidationError("Foto-ID bereits im Album.");
        }
    }

    private void insertPhoto(Photo photo) {
        photosByHash.put(photo.hash(), photo);
        photoIds.add(photo.id());
    }

    public void editDescription(String description) {
        ensureActive();
        String validatedDescription = validateAndNormalizeDescription(description);
        if (Objects.equals(this.description, validatedDescription)) {
            return;
        }
        advanceVersion();
        this.description = validatedDescription;
    }

    public static String validateAndNormalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String normalizedDescription = Normalizer.normalize(description, Normalizer.Form.NFC);
        if (normalizedDescription.codePointCount(0, normalizedDescription.length()) > 500) {
            throw new ValidationError("Die Albumbeschreibung darf höchstens 500 Zeichen enthalten.");
        }
        return normalizedDescription;
    }

    public Photo removePhoto(UUID photoId) {
        ensureActive();
        Photo photo = findPhotoById(photoId)
                .orElseThrow(() -> new ValidationError("Das Foto ist nicht im Album."));
        advanceVersion();
        photosByHash.remove(photo.hash());
        photoIds.remove(photo.id());
        return photo;
    }

    public int photoIndex(UUID photoId) {
        List<Photo> currentPhotos = photos();
        for (int index = 0; index < currentPhotos.size(); index++) {
            if (currentPhotos.get(index).id().equals(photoId)) {
                return index;
            }
        }
        throw new ValidationError("Das Foto ist nicht im Album.");
    }

    /** Stellt nach einem fehlgeschlagenen Papierkorb-Commit den ursprünglichen Zustand wieder her. */
    public void restorePhoto(Photo photo, int index) {
        ensureActive();
        if (photo == null || index < 0 || index > photosByHash.size()) {
            throw new ValidationError("Das Foto kann nicht an seiner ursprünglichen Position wiederhergestellt werden.");
        }
        validatePersistedPhoto(photo);
        List<Photo> restored = new java.util.ArrayList<>(photos());
        restored.add(index, photo);
        advanceVersion();
        photosByHash.clear();
        photoIds.clear();
        for (Photo restoredPhoto : restored) {
            insertPhoto(restoredPhoto);
        }
    }

    public Photo editPhotoMetadata(UUID photoId, String title, String description) {
        ensureActive();
        Photo current = findPhotoById(photoId)
                .orElseThrow(() -> new ValidationError("Das Foto ist nicht im Album."));
        Photo updated = current.editMetadata(title, description);
        if (current.title().equals(updated.title())
                && Objects.equals(current.description(), updated.description())) {
            return current;
        }
        advanceVersion();
        photosByHash.put(updated.hash(), updated);
        return updated;
    }

    public Optional<Photo> findPhotoById(UUID photoId) {
        if (photoId == null) {
            return Optional.empty();
        }
        return photosByHash.values().stream()
                .filter(candidate -> candidate.id().equals(photoId))
                .findFirst();
    }

    public Photo editPhotoTags(UUID photoId, List<String> tags) {
        ensureActive();
        Photo current = findPhotoById(photoId)
                .orElseThrow(() -> new ValidationError("Das Foto ist nicht im Album."));
        Photo updated = current.editTags(tags);
        if (current.tags().equals(updated.tags())) {
            return current;
        }
        advanceVersion();
        photosByHash.put(updated.hash(), updated);
        return updated;
    }

    public void sort(SortOrder order) {
        ensureActive();
        if (order == null) {
            throw new ValidationError("Die Sortierung fehlt.");
        }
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
        requireVersion(expectedVersion);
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

    public void requireVersion(long expectedVersion) {
        if (version != expectedVersion) {
            throw new VersionConflict("Das Album wurde geändert. Bitte bestätige die Aktion erneut.");
        }
    }

    public void ensureActive() {
        if (deletedAt != null) {
            throw new ValidationError("Das Album ist gelöscht und kann nicht bearbeitet werden.");
        }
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
