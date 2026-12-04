package de.dhbw.photoalbum.application.service;

import de.dhbw.photoalbum.application.AddPhotoCommand;
import de.dhbw.photoalbum.application.PhotoPage;
import de.dhbw.photoalbum.application.PhotoPageRequest;
import de.dhbw.photoalbum.application.PhotoView;
import de.dhbw.photoalbum.application.StagedImage;
import de.dhbw.photoalbum.application.StoredPhoto;
import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.PersistenceError;
import de.dhbw.photoalbum.application.error.PhotoNotFound;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.application.port.AlbumRepository;
import de.dhbw.photoalbum.application.port.ImageFactsInspector;
import de.dhbw.photoalbum.application.port.ImageHasher;
import de.dhbw.photoalbum.application.port.PhotoStorage;
import de.dhbw.photoalbum.application.usecase.AddPhotoUseCase;
import de.dhbw.photoalbum.application.usecase.ManagePhotosUseCase;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.ImageFacts;
import de.dhbw.photoalbum.domain.ImportPolicy;
import de.dhbw.photoalbum.domain.Photo;
import de.dhbw.photoalbum.domain.SortOrder;
import de.dhbw.photoalbum.domain.ValidationError;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Anwendungsfälle für Fotoimport, Vorschauen, Metadaten und Entfernen. */
public final class PhotoApplicationService implements AddPhotoUseCase, ManagePhotosUseCase {
    private final AlbumRepository albums;
    private final PhotoStorage photos;
    private final ImageFactsInspector inspector;
    private final ImageHasher hasher;
    private final ImportPolicy importPolicy;

    public PhotoApplicationService(AlbumRepository albums, PhotoStorage photos,
                                   ImageFactsInspector inspector, ImageHasher hasher) {
        this(albums, photos, inspector, hasher, ImportPolicy.DEFAULT);
    }

    public PhotoApplicationService(AlbumRepository albums, PhotoStorage photos,
                                   ImageFactsInspector inspector, ImageHasher hasher,
                                   ImportPolicy importPolicy) {
        this.albums = Objects.requireNonNull(albums, "AlbumRepository fehlt");
        this.photos = Objects.requireNonNull(photos, "PhotoStorage fehlt");
        this.inspector = Objects.requireNonNull(inspector, "ImageFactsInspector fehlt");
        this.hasher = Objects.requireNonNull(hasher, "ImageHasher fehlt");
        this.importPolicy = Objects.requireNonNull(importPolicy, "ImportPolicy fehlt");
    }

    @Override
    public PhotoView addPhoto(AddPhotoCommand command) {
        if (command == null || command.albumId() == null || command.source() == null) {
            throw new ValidationError("Album und Fotoquelle müssen angegeben werden.");
        }
        String title = Photo.validateAndNormalizeTitle(command.title());
        String description = Photo.validateAndNormalizeDescription(command.description());

        return albums.withAlbumLock(command.albumId(), () -> {
            Album album = findActiveAlbum(command.albumId());
            StagedImage staged = photos.stage(command.source(), importPolicy.maxFileBytes());
            StoredPhoto stored = null;
            boolean committed = false;
            try {
                ImageFacts facts = inspector.inspect(staged);
                importPolicy.check(facts);
                String hash = Photo.validateAndNormalizeHash(hasher.sha256(staged));
                album.checkCanAdd(hash);
                Photo photo = albums.findReusablePhotoByHash(hash).orElse(null);
                if (photo == null) {
                    stored = photos.store(staged);
                    photo = stored.toPhoto(hash, title, description);
                } else {
                    albums.sharePhoto(photo);
                }
                album.addPhoto(photo);
                albums.save(album);
                committed = true;
                return view(photo);
            } finally {
                photos.discardStage(staged);
                if (stored != null && !committed) {
                    photos.removeStored(stored);
                }
            }
        });
    }

    @Override
    public PhotoView addExistingPhoto(UUID sourceAlbumId, UUID photoId, UUID targetAlbumId) {
        requireActiveAlbumId(sourceAlbumId);
        requireActiveAlbumId(targetAlbumId);
        return albums.withAlbumLock(targetAlbumId, () -> {
            Photo photo = findActiveAlbum(sourceAlbumId).findPhotoById(photoId)
                    .orElseThrow(() -> new PhotoNotFound("Das Foto wurde im Album nicht gefunden."));
            Album target = findActiveAlbum(targetAlbumId);
            target.addPhoto(photo);
            albums.sharePhoto(photo);
            albums.save(target);
            return view(photo);
        });
    }

    @Override
    public PhotoPage listPhotos(UUID albumId, PhotoPageRequest request, SortOrder order) {
        requireActiveAlbumId(albumId);
        if (request == null || order == null) {
            throw new ValidationError("Vorschauseite und Sortierung müssen angegeben werden.");
        }
        return albums.withAlbumLock(albumId, () -> {
            findActiveAlbum(albumId);
            return photos.loadPage(albumId, request, order);
        });
    }

    @Override
    public byte[] readPreview(UUID albumId, String previewRef) {
        requireActiveAlbumId(albumId);
        if (previewRef == null || previewRef.isBlank()) {
            throw new ValidationError("Vorschaureferenz fehlt.");
        }
        return albums.withAlbumLock(albumId, () -> photos.readPreview(findActiveAlbum(albumId), previewRef));
    }

    @Override
    public PhotoView editPhotoMetadata(UUID albumId, UUID photoId, String title,
                                       String description, long expectedVersion) {
        requireActiveAlbumId(albumId);
        if (photoId == null) {
            throw new ValidationError("Foto-ID fehlt.");
        }
        String normalizedTitle = Photo.validateAndNormalizeTitle(title);
        String normalizedDescription = Photo.validateAndNormalizeDescription(description);
        return albums.withAlbumLock(albumId, () -> {
            Album album = findActiveAlbum(albumId);
            album.requireVersion(expectedVersion);
            Photo current = album.findPhotoById(photoId)
                    .orElseThrow(() -> new PhotoNotFound("Das Foto wurde im Album nicht gefunden."));
            Photo updated = album.editPhotoMetadata(photoId, normalizedTitle, normalizedDescription);
            if (updated != current && !albums.updateSharedPhoto(updated)) {
                albums.save(album);
            }
            return view(updated);
        });
    }

    @Override
    public PhotoView editPhotoTags(UUID albumId, UUID photoId, List<String> tags, long expectedVersion) {
        requireActiveAlbumId(albumId);
        return albums.withAlbumLock(albumId, () -> {
            Album album = findActiveAlbum(albumId);
            album.requireVersion(expectedVersion);
            Photo current = album.findPhotoById(photoId)
                    .orElseThrow(() -> new PhotoNotFound("Das Foto wurde im Album nicht gefunden."));
            Photo updated = album.editPhotoTags(photoId, tags);
            if (updated != current && !albums.updateSharedPhoto(updated)) {
                albums.save(album);
            }
            return view(updated);
        });
    }

    @Override
    public void removePhoto(UUID albumId, UUID photoId, long expectedVersion) {
        requireActiveAlbumId(albumId);
        if (photoId == null) {
            throw new ValidationError("Foto-ID fehlt.");
        }
        albums.withAlbumLock(albumId, () -> {
            Album album = findActiveAlbum(albumId);
            album.requireVersion(expectedVersion);
            album.findPhotoById(photoId)
                    .orElseThrow(() -> new PhotoNotFound("Das Foto wurde im Album nicht gefunden."));
            int originalIndex = album.photoIndex(photoId);
            Photo removed = album.removePhoto(photoId);
            photos.recordPhotoRemoval(albumId, removed);
            albums.save(album);
            try {
                photos.movePhotoToTrash(albumId, removed);
            } catch (StorageError storageError) {
                album.restorePhoto(removed, originalIndex);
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

    private Album findActiveAlbum(UUID albumId) {
        Album album = albums.findById(albumId);
        if (album.deletedAt() != null) {
            throw new AlbumNotFound("Das aktive Album wurde nicht gefunden.");
        }
        return album;
    }

    private static void requireActiveAlbumId(UUID albumId) {
        if (albumId == null) {
            throw new ValidationError("Album-ID fehlt.");
        }
    }

    private static PhotoView view(Photo photo) {
        return new PhotoView(photo.id(), photo.title(), photo.description(), photo.previewRef(), photo.tags());
    }
}
