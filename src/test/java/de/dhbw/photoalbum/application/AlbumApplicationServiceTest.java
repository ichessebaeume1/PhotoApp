package de.dhbw.photoalbum.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.PersistenceError;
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

    /** AK-06.3, A-08: kleinster freier Zusatz; andere Alben bleiben unverändert. */
    @Test
    void renameToAnOccupiedNameUsesTheSmallestFreeSuffix() {
        AlbumDetails taken = service.createAlbum("Urlaub", null);
        AlbumDetails other = service.createAlbum("Familie", null);

        AlbumDetails renamed = service.renameAlbum(other.summary().id(), "Urlaub", other.summary().version());

        assertEquals("Urlaub1", renamed.summary().name());
        assertEquals("Urlaub", service.getAlbum(taken.summary().id()).summary().name());
        assertEquals(0, service.getAlbum(taken.summary().id()).summary().version());
    }

    /** A-08 Grenzfall: belegter Name mit 50 Zeichen lässt keinen Platz für einen Zusatz. */
    @Test
    void occupiedNameWithoutRoomForASuffixIsRejectedWithoutCreatingAnAlbum() {
        String fiftyCharacters = "n".repeat(50);
        service.createAlbum(fiftyCharacters, null);

        assertThrows(ValidationError.class, () -> service.createAlbum(fiftyCharacters, null));

        assertEquals(List.of(fiftyCharacters), service.listAlbums().stream().map(AlbumSummary::name).toList());
    }

    /** AK-06.2: ungültiger neuer Name lässt den gespeicherten Namen und die Version unverändert. */
    @Test
    void invalidNewNameKeepsTheStoredName() {
        AlbumDetails created = service.createAlbum("Bleibt", null);
        UUID id = created.summary().id();

        assertThrows(ValidationError.class, () -> service.renameAlbum(id, "   ", 0));
        assertThrows(ValidationError.class, () -> service.renameAlbum(id, "x".repeat(51), 0));

        assertEquals(created.summary(), service.getAlbum(id).summary());
    }

    /** AK-04.3: Speicherfehler beim Anlegen lässt die Albumliste unverändert. */
    @Test
    void failedSaveWhileCreatingLeavesTheAlbumListUnchanged() {
        service.createAlbum("Vorhanden", null);
        albums.failNextSave = true;

        assertThrows(PersistenceError.class, () -> service.createAlbum("Neu", null));

        assertEquals(List.of("Vorhanden"), service.listAlbums().stream().map(AlbumSummary::name).toList());
    }

    /** AK-08.2 und AK-08.4: 501 Zeichen abgelehnt, leere Beschreibung erlaubt. */
    @Test
    void descriptionBoundariesAtServiceLevel() {
        AlbumDetails created = service.createAlbum("Album", "Alt");
        UUID id = created.summary().id();

        assertThrows(ValidationError.class, () -> service.editAlbumDescription(id, "x".repeat(501), 0));
        assertEquals("Alt", service.getAlbum(id).description());
        assertEquals(0, service.getAlbum(id).summary().version());

        assertEquals("", service.editAlbumDescription(id, "", 0).description());
        assertEquals(1, service.getAlbum(id).summary().version());
    }

    /** ADR-003: Scheitert auch das Zurücksetzen, bleibt das Album gelöscht und beide Fehler sind sichtbar. */
    @Test
    void failedRollbackKeepsTheAlbumDeletedAndReportsBothErrors() {
        AlbumDetails created = service.createAlbum("Album", null);
        photos.failMoveToTrash = true;
        albums.failSaveAfter = 2;

        PersistenceError error = assertThrows(PersistenceError.class,
                () -> service.confirmDeletion(created.summary().id(), created.summary().version()));

        assertTrue(error.getSuppressed()[0] instanceof StorageError);
        assertEquals(java.time.Instant.EPOCH, albums.findById(created.summary().id()).deletedAt());
        assertEquals(List.of(), service.listAlbums());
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
