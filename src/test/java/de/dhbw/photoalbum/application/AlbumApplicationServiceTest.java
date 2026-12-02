package de.dhbw.photoalbum.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.application.service.AlbumApplicationService;
import de.dhbw.photoalbum.domain.ValidationError;
import de.dhbw.photoalbum.domain.VersionConflict;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class AlbumApplicationServiceTest {
    private final InMemoryAlbumRepository albums = new InMemoryAlbumRepository();
    private final StubPhotoStorage photos = new StubPhotoStorage();
    private final AlbumApplicationService service = new AlbumApplicationService(
            albums, photos, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

    @Test
    void createsAndDisambiguatesNamesUsingTheSmallestAvailableSuffix() {
        assertEquals("Reise", service.createAlbum(" Reise ", null).summary().name());
        service.createAlbum("Reise2", null);
        assertEquals("Reise1", service.createAlbum("Reise", null).summary().name());
        assertEquals("Reise3", service.createAlbum("Reise", null).summary().name());

        assertThrows(ValidationError.class, () -> service.createAlbum(" ", null));
        assertEquals(4, service.listAlbums().size());
    }

    @Test
    void staleRenameDoesNotChangeTheStoredAlbum() {
        AlbumDetails created = service.createAlbum("Alt", null);
        assertThrows(VersionConflict.class,
                () -> service.renameAlbum(created.summary().id(), "Neu", 4));
        assertEquals("Alt", service.getAlbum(created.summary().id()).summary().name());
        assertEquals(0, service.getAlbum(created.summary().id()).summary().version());
    }

    @Test
    void concurrentCreateAndRenameCannotClaimTheSameAlbumName() throws Exception {
        AlbumDetails existing = service.createAlbum("Start", null);
        albums.requireNameLockForWrites = true;
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<String> create = executor.submit(() -> {
                ready.countDown();
                start.await();
                return service.createAlbum("Reise", null).summary().name();
            });
            Future<String> rename = executor.submit(() -> {
                ready.countDown();
                start.await();
                return service.renameAlbum(existing.summary().id(), "Reise",
                        existing.summary().version()).summary().name();
            });

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            Set<String> resultNames = new HashSet<>(List.of(
                    create.get(5, TimeUnit.SECONDS), rename.get(5, TimeUnit.SECONDS)));

            assertEquals(Set.of("Reise", "Reise1"), resultNames);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void failedAlbumTrashMoveRestoresActiveState() {
        AlbumDetails created = service.createAlbum("Album", null);
        photos.failMoveToTrash = true;

        assertThrows(StorageError.class,
                () -> service.confirmDeletion(created.summary().id(), created.summary().version()));

        AlbumDetails persisted = service.getAlbum(created.summary().id());
        assertNull(albums.findById(persisted.summary().id()).deletedAt());
        assertEquals(2, persisted.summary().version());
    }

    @Test
    void deletePreviewDoesNotChangeAlbumAndUnknownAlbumIsRejected() {
        UUID missingId = UUID.randomUUID();
        assertThrows(AlbumNotFound.class, () -> service.requestDeletion(missingId));
        AlbumDetails created = service.createAlbum("Album", null);
        assertEquals(created.summary(), service.requestDeletion(created.summary().id()));
        assertEquals(0, service.getAlbum(created.summary().id()).summary().version());
    }
}
