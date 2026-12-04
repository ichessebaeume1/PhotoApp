package de.dhbw.photoalbum.application.service;

import de.dhbw.photoalbum.application.TrashEntry;
import de.dhbw.photoalbum.application.port.AlbumRepository;
import de.dhbw.photoalbum.application.port.TrashStorage;
import de.dhbw.photoalbum.application.usecase.ManageTrashUseCase;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.ValidationError;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

public final class TrashApplicationService implements ManageTrashUseCase {
    private final AlbumRepository albums;
    private final TrashStorage trash;
    private final Clock clock;

    public TrashApplicationService(AlbumRepository albums, TrashStorage trash, Clock clock) {
        this.albums = albums;
        this.trash = trash;
        this.clock = clock;
    }

    @Override
    public List<TrashEntry> listTrash() {
        return trash.findAll();
    }

    public void purgeExpired() {
        var now = clock.instant();
        for (TrashEntry entry : trash.findAll()) {
            if (!now.isBefore(entry.expiresAt())) {
                albums.withAlbumLock(entry.albumId(), () -> {
                    if (trash.findAll().stream().anyMatch(current -> current.id().equals(entry.id()))) {
                        trash.purge(entry.id());
                    }
                    return null;
                });
            }
        }
    }

    @Override
    public TrashEntry requestPermanentDeletion(UUID entryId) {
        return findEntry(entryId);
    }

    @Override
    public void confirmPermanentDeletion(UUID entryId) {
        TrashEntry entry = findEntry(entryId);
        albums.withAlbumLock(entry.albumId(), () -> {
            findEntry(entryId);
            trash.purge(entryId);
            return null;
        });
    }

    @Override
    public void restore(UUID entryId) {
        TrashEntry entry = findEntry(entryId);
        albums.withAlbumLock(entry.albumId(), () -> {
            TrashEntry current = findEntry(entryId);
            if (!clock.instant().isBefore(current.expiresAt())) {
                throw new ValidationError("Die Frist für die Wiederherstellung ist abgelaufen.");
            }
            Album album = albums.findById(current.albumId());
            if (current.isAlbum()) {
                album.restore();
            } else {
                album.addPhoto(trash.findPhoto(entryId));
            }
            trash.copyForRestore(entryId);
            albums.save(album);
            trash.purge(entryId);
            return null;
        });
    }

    private TrashEntry findEntry(UUID entryId) {
        return trash.findAll().stream().filter(entry -> entry.id().equals(entryId)).findFirst()
                .orElseThrow(() -> new ValidationError("Der Papierkorbeintrag wurde nicht gefunden."));
    }
}
