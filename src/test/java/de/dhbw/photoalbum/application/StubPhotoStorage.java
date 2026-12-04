package de.dhbw.photoalbum.application;

import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.application.port.PhotoStorage;
import de.dhbw.photoalbum.domain.Photo;
import de.dhbw.photoalbum.domain.SortOrder;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

final class StubPhotoStorage implements PhotoStorage {
    int stageCount;
    int discardCount;
    int storeCount;
    int removeStoredCount;
    int movePhotoCount;
    int recordRemovalCount;
    boolean failRecordPhotoRemoval;
    Photo lastTrashedPhoto;
    boolean failMoveToTrash;
    boolean failMovePhotoToTrash;
    String hash = "a".repeat(64);
    private int photoNumber;

    @Override
    public StagedImage stage(SourceRef source, long maxFileBytes) {
        stageCount++;
        return new StagedImage(UUID.randomUUID());
    }

    @Override
    public StoredPhoto store(StagedImage staged) {
        storeCount++;
        UUID id = new UUID(0, ++photoNumber);
        return new StoredPhoto(id, "stored/" + photoNumber, "preview/" + photoNumber, Instant.EPOCH);
    }

    @Override
    public void discardStage(StagedImage staged) {
        discardCount++;
    }

    @Override
    public void removeStored(StoredPhoto stored) {
        removeStoredCount++;
    }

    @Override
    public TrashResult moveToTrash(UUID albumId) {
        if (failMoveToTrash) {
            throw new StorageError("Papierkorb fehlgeschlagen.");
        }
        return new TrashResult(false);
    }

    @Override
    public void recordPhotoRemoval(UUID albumId, Photo photo) {
        recordRemovalCount++;
        if (failRecordPhotoRemoval) {
            throw new StorageError("Journal fehlgeschlagen.");
        }
    }

    @Override
    public TrashResult movePhotoToTrash(UUID albumId, Photo photo) {
        movePhotoCount++;
        lastTrashedPhoto = photo;
        if (failMovePhotoToTrash) {
            throw new StorageError("Papierkorb fehlgeschlagen.");
        }
        return new TrashResult(false);
    }

    @Override
    public PhotoPage loadPage(UUID albumId, PhotoPageRequest request, SortOrder order) {
        return new PhotoPage(List.of(), request.offset(), false, 0);
    }

    @Override
    public byte[] readPreview(UUID albumId, String previewRef) {
        return new byte[0];
    }
}
