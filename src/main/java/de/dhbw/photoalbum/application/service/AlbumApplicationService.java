package de.dhbw.photoalbum.application.service;

import de.dhbw.photoalbum.application.AlbumDetails;
import de.dhbw.photoalbum.application.AlbumSummary;
import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.PersistenceError;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.application.port.AlbumRepository;
import de.dhbw.photoalbum.application.port.PhotoStorage;
import de.dhbw.photoalbum.application.usecase.DeleteAlbumUseCase;
import de.dhbw.photoalbum.application.usecase.ManageAlbumsUseCase;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.ValidationError;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Anwendungsfälle zum Erstellen, Anzeigen, Bearbeiten und Löschen von Alben. */
public final class AlbumApplicationService implements ManageAlbumsUseCase, DeleteAlbumUseCase {
    private final AlbumRepository albums;
    private final PhotoStorage photos;
    private final Clock clock;

    public AlbumApplicationService(AlbumRepository albums, PhotoStorage photos) {
        this(albums, photos, Clock.systemUTC());
    }

    public AlbumApplicationService(AlbumRepository albums, PhotoStorage photos, Clock clock) {
        this.albums = Objects.requireNonNull(albums, "AlbumRepository fehlt");
        this.photos = Objects.requireNonNull(photos, "PhotoStorage fehlt");
        this.clock = Objects.requireNonNull(clock, "Clock fehlt");
    }

    @Override
    public AlbumDetails createAlbum(String name, String description) {
        String normalizedName = Album.validateAndNormalizeName(name);
        String normalizedDescription = Album.validateAndNormalizeDescription(description);
        UUID id = UUID.randomUUID();
        return albums.withAlbumNameLock(() -> {
            String uniqueName = uniqueName(normalizedName, id);
            Album album = new Album(id, uniqueName, normalizedDescription, 0, null, List.of());
            albums.save(album);
            return details(album);
        });
    }

    @Override
    public List<AlbumSummary> listAlbums() {
        return List.copyOf(albums.findAll());
    }

    @Override
    public AlbumDetails getAlbum(UUID albumId) {
        return details(findActiveAlbum(albumId));
    }

    @Override
    public AlbumDetails renameAlbum(UUID albumId, String name, long expectedVersion) {
        String normalizedName = Album.validateAndNormalizeName(name);
        return albums.withAlbumLock(requireId(albumId), () -> {
            return albums.withAlbumNameLock(() -> {
                Album album = findActiveAlbum(albumId);
                album.requireVersion(expectedVersion);
                String uniqueName = uniqueName(normalizedName, albumId);
                long previousVersion = album.version();
                album.rename(uniqueName);
                if (album.version() != previousVersion) {
                    albums.save(album);
                }
                return details(album);
            });
        });
    }

    @Override
    public AlbumDetails editAlbumDescription(UUID albumId, String description, long expectedVersion) {
        String normalizedDescription = Album.validateAndNormalizeDescription(description);
        return albums.withAlbumLock(requireId(albumId), () -> {
            Album album = findActiveAlbum(albumId);
            album.requireVersion(expectedVersion);
            long previousVersion = album.version();
            album.editDescription(normalizedDescription);
            if (album.version() != previousVersion) {
                albums.save(album);
            }
            return details(album);
        });
    }

    @Override
    public AlbumSummary requestDeletion(UUID albumId) {
        return summary(findActiveAlbum(albumId));
    }

    @Override
    public void confirmDeletion(UUID albumId, long expectedVersion) {
        albums.withAlbumLock(requireId(albumId), () -> {
            Album album = findActiveAlbum(albumId);
            album.markAsDeleted(clock.instant(), expectedVersion);
            albums.save(album);
            try {
                photos.moveToTrash(albumId);
            } catch (StorageError storageError) {
                album.restore();
                try {
                    albums.save(album);
                } catch (PersistenceError rollbackError) {
                    rollbackError.addSuppressed(storageError);
                    throw rollbackError;
                }
                throw storageError;
            }
            return null;
        });
    }

    private String uniqueName(String requestedName, UUID excludedAlbumId) {
        Set<String> names = new HashSet<>();
        for (AlbumSummary summary : albums.findAll()) {
            if (!summary.id().equals(excludedAlbumId)) {
                names.add(summary.name());
            }
        }
        if (!names.contains(requestedName)) {
            return requestedName;
        }
        for (int suffix = 1; suffix > 0; suffix++) {
            String numericSuffix = Integer.toString(suffix);
            int allowedBaseLength = 50 - numericSuffix.codePointCount(0, numericSuffix.length());
            if (requestedName.codePointCount(0, requestedName.length()) > allowedBaseLength) {
                throw new ValidationError("Für den eindeutigen Albumnamen ist kein Platz innerhalb von 50 Zeichen.");
            }
            String candidate = requestedName + numericSuffix;
            if (!names.contains(candidate)) {
                return candidate;
            }
        }
        throw new ValidationError("Für den Albumnamen konnte kein eindeutiger Zusatz gebildet werden.");
    }

    private Album findActiveAlbum(UUID albumId) {
        Album album = albums.findById(requireId(albumId));
        if (album.deletedAt() != null) {
            throw new AlbumNotFound("Das aktive Album wurde nicht gefunden.");
        }
        return album;
    }

    private static UUID requireId(UUID albumId) {
        if (albumId == null) {
            throw new ValidationError("Album-ID fehlt.");
        }
        return albumId;
    }

    private static AlbumDetails details(Album album) {
        return new AlbumDetails(summary(album), album.description());
    }

    private static AlbumSummary summary(Album album) {
        return new AlbumSummary(album.id(), album.name(), album.photoCount(), album.version());
    }
}
