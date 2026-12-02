package de.dhbw.photoalbum.domain;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AlbumTest {
    private Photo photo(int n) {
        return new Photo(new UUID(0, n), String.format("%064x", n), "photos/" + n,
                Instant.EPOCH, "Foto " + n, null);
    }

    @Test void invalidRenamePreservesName() {
        Album album = new Album(UUID.randomUUID(), "Urlaub");
        for (String invalid : new String[] {"", "   ", "a".repeat(51)}) {
            assertThrows(ValidationError.class, () -> album.rename(invalid));
            assertEquals("Urlaub", album.name());
        }
        album.rename("a".repeat(50));
        assertEquals(50, album.name().length());
    }

    @Test void normalizesAlbumNamesAndCountsUnicodeCodePoints() {
        Album album = new Album(UUID.randomUUID(), "  A\u0308  ");
        assertEquals("Ä", album.name());

        album.rename("\uD83D\uDE00".repeat(50));
        assertEquals(50, album.name().codePointCount(0, album.name().length()));
        assertThrows(ValidationError.class, () -> album.rename("\uD83D\uDE00".repeat(51)));
        assertEquals("\uD83D\uDE00".repeat(50), album.name());
    }

    @Test void normalizesDescriptionAndRejectsOverlongTextWithoutChangingVersion() {
        Album album = new Album(UUID.randomUUID(), "Album", "A\u0308", 0, null,
                java.util.List.of());
        assertEquals("Ä", album.description());
        assertThrows(ValidationError.class, () -> album.editDescription("x".repeat(501)));
        assertEquals("Ä", album.description());
        assertEquals(0, album.version());

        album.editDescription("x".repeat(500));
        assertEquals(1, album.version());
    }

    @Test void rejectsDuplicateContentWithoutChangeButAllowsItInAnotherAlbum() {
        Album first = new Album(UUID.randomUUID(), "A");
        Album second = new Album(UUID.randomUUID(), "B");
        Photo original = photo(1);
        first.addPhoto(original);
        Photo sameContent = new Photo(UUID.randomUUID(), original.hash().toUpperCase(), "another",
                Instant.EPOCH, "Kopie", null);
        assertThrows(DuplicatePhoto.class, () -> first.addPhoto(sameContent));
        assertEquals(java.util.List.of(original), first.photos());
        second.addPhoto(sameContent);
        assertEquals(1, second.photoCount());
    }

    @Test void acceptsTenThousandAndRejectsNextWithoutChangingState() {
        Album album = new Album(UUID.randomUUID(), "Großes Album");
        for (int n = 1; n <= 9_999; n++) album.addPhoto(photo(n));
        assertEquals(9_999, album.photoCount());
        album.addPhoto(photo(10_000));
        var before = album.photos();
        assertThrows(AlbumFull.class, () -> album.addPhoto(photo(10_001)));
        assertEquals(10_000, album.photoCount());
        assertEquals(before, album.photos());
        assertThrows(UnsupportedOperationException.class, () -> album.photos().clear());
    }

    @Test void rejectsReuseOfPhotoIdentityWithoutChangingState() {
        Album album = new Album(UUID.randomUUID(), "A");
        Photo original = photo(1);
        album.addPhoto(original);
        Photo conflicting = new Photo(original.id(), photo(2).hash(), "other",
                Instant.EPOCH, "Anderes Foto", null);
        assertThrows(ValidationError.class, () -> album.addPhoto(conflicting));
        assertEquals(java.util.List.of(original), album.photos());
    }

    @Test void reconstructsPersistedVersionAndPreservesDeletionTimeOnRepeatedDeletion() {
        Album album = new Album(UUID.randomUUID(), "A", null, 7, null,
                java.util.List.of(photo(1)));
        assertThrows(VersionConflict.class, () -> album.markAsDeleted(Instant.EPOCH, 6));
        assertNull(album.deletedAt());
        assertEquals(7, album.version());
        album.markAsDeleted(Instant.EPOCH, 7);
        assertThrows(ValidationError.class, () -> album.markAsDeleted(Instant.EPOCH.plusSeconds(1), 8));
        assertEquals(Instant.EPOCH, album.deletedAt());
        assertEquals(8, album.version());
        album.restore();
        assertNull(album.deletedAt());
        assertEquals(9, album.version());
        assertEquals(1, album.photoCount());
    }

    @Test void invalidPhotoDescriptionPreservesBothMetadataFields() {
        Album album = new Album(UUID.randomUUID(), "A");
        Photo photo = photo(1);
        album.addPhoto(photo);
        assertThrows(ValidationError.class,
                () -> album.editPhotoMetadata(photo.id(), "Neuer Titel", "a".repeat(501)));
        assertEquals(java.util.List.of(photo), album.photos());
        assertEquals(1, album.version());
        Photo updated = album.editPhotoMetadata(photo.id(), "  A\u0308  ", "Neu");
        assertEquals("Ä", updated.title());
        assertEquals(2, album.version());
    }

    @Test void unchangedAlbumMetadataPreservesVersion() {
        Album album = new Album(UUID.randomUUID(), "Urlaub");
        album.rename("  Urlaub  ");
        album.editDescription(null);
        assertEquals(0, album.version());

        album.rename("Reise");
        assertEquals(1, album.version());
        album.editDescription("Sommer");
        album.editDescription("Sommer");
        assertEquals(2, album.version());
    }

    @Test void normalizedPhotoTitleAndUnchangedDescriptionPreserveVersion() {
        Album album = new Album(UUID.randomUUID(), "Urlaub");
        Photo original = photo(1).editMetadata("Ä", "Sommer");
        album.addPhoto(original);

        assertSame(original, album.editPhotoMetadata(original.id(), "  A\u0308  ", "Sommer"));
        assertEquals(1, album.version());

        album.editPhotoMetadata(original.id(), "Ä", null);
        assertEquals(2, album.version());
    }

    @Test void photoTextBoundariesUseNormalizedUnicodeCodePoints() {
        String hundredCodePoints = "\uD83D\uDE00".repeat(100);
        Photo photo = photo(1).editMetadata(hundredCodePoints, "x".repeat(500));
        assertEquals(100, photo.title().codePointCount(0, photo.title().length()));
        assertEquals(500, photo.description().codePointCount(0, photo.description().length()));
        assertThrows(ValidationError.class,
                () -> photo.editMetadata("\uD83D\uDE00".repeat(101), null));
        assertThrows(ValidationError.class,
                () -> photo.editMetadata("Valid", "x".repeat(501)));
        assertEquals(hundredCodePoints, photo.title());
        assertEquals("x".repeat(500), photo.description());
    }

    @Test void deletedAlbumCanBeReconstructedButCannotBeMutated() {
        Photo savedPhoto = photo(1);
        Album deleted = new Album(UUID.randomUUID(), "Album", null, 2, Instant.EPOCH,
                java.util.List.of(savedPhoto));

        assertThrows(ValidationError.class, () -> deleted.rename("Neuer Name"));
        assertThrows(ValidationError.class, () -> deleted.addPhoto(photo(2)));
        assertThrows(ValidationError.class, () -> deleted.removePhoto(savedPhoto.id()));
        assertEquals("Album", deleted.name());
        assertEquals(java.util.List.of(savedPhoto), deleted.photos());
        assertEquals(2, deleted.version());
    }

    @Test void sortingOnlyAdvancesVersionWhenPhotoOrderChanges() {
        Photo first = photo(1);
        Photo second = photo(2);
        Album album = new Album(UUID.randomUUID(), "Urlaub", null, 7, null,
                java.util.List.of(second, first));
        album.sort(SortOrder.ALPHABETICAL);
        assertEquals(java.util.List.of(first, second), album.photos());
        assertEquals(8, album.version());

        album.sort(SortOrder.ALPHABETICAL);
        assertEquals(8, album.version());
    }
}
