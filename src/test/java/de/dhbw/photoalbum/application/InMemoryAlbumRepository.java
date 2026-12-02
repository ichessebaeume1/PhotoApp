package de.dhbw.photoalbum.application;

import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.PersistenceError;
import de.dhbw.photoalbum.application.port.AlbumRepository;
import de.dhbw.photoalbum.domain.Album;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

final class InMemoryAlbumRepository implements AlbumRepository {
    private final Map<UUID, Album> stored = new HashMap<>();
    private final Map<UUID, Object> locks = new HashMap<>();
    boolean failNextSave;

    @Override
    public synchronized Album findById(UUID albumId) {
        Album album = stored.get(albumId);
        if (album == null) {
            throw new AlbumNotFound("Album nicht gefunden.");
        }
        return copy(album);
    }

    @Override
    public synchronized List<AlbumSummary> findAll() {
        List<AlbumSummary> result = new ArrayList<>();
        for (Album album : stored.values()) {
            if (album.deletedAt() == null) {
                result.add(new AlbumSummary(album.id(), album.name(), album.photoCount(), album.version()));
            }
        }
        return List.copyOf(result);
    }

    @Override
    public <T> T withAlbumLock(UUID albumId, Supplier<T> operation) {
        Object lock;
        synchronized (this) {
            lock = locks.computeIfAbsent(albumId, ignored -> new Object());
        }
        synchronized (lock) {
            return operation.get();
        }
    }

    @Override
    public synchronized void save(Album album) {
        if (failNextSave) {
            failNextSave = false;
            throw new PersistenceError("Speichern fehlgeschlagen.");
        }
        stored.put(album.id(), copy(album));
    }

    private static Album copy(Album album) {
        return new Album(album.id(), album.name(), album.description(), album.version(),
                album.deletedAt(), album.photos());
    }
}
