package de.dhbw.photoalbum.application.usecase;

import de.dhbw.photoalbum.application.PhotoPage;
import de.dhbw.photoalbum.application.PhotoPageRequest;
import de.dhbw.photoalbum.application.PhotoView;
import de.dhbw.photoalbum.application.error.PhotoNotFound;
import de.dhbw.photoalbum.domain.SortOrder;
import java.util.List;
import java.util.UUID;

public interface ManagePhotosUseCase {
    default PhotoPage listPhotos(UUID albumId, int offset, int limit, SortOrder order) {
        return listPhotos(albumId, new PhotoPageRequest(offset, limit), order);
    }

    /** Bei Limit 0 ist die Vorschauseite leer. */
    PhotoPage listPhotos(UUID albumId, PhotoPageRequest request, SortOrder order);

    /** Liefert die Vorschaudaten für die abgefragte Referenz. */
    byte[] readPreview(UUID albumId, String previewRef);

    /** @throws PhotoNotFound wenn das Foto im aktiven Album fehlt */
    PhotoView editPhotoMetadata(UUID albumId, UUID photoId, String title, String description,
                                long expectedVersion);

    PhotoView editPhotoTags(UUID albumId, UUID photoId, List<String> tags, long expectedVersion);

    PhotoView addExistingPhoto(UUID sourceAlbumId, UUID photoId, UUID targetAlbumId);

    /** Verschiebt das Foto gemäß ADR-003 in den Papierkorb. */
    void removePhoto(UUID albumId, UUID photoId, long expectedVersion);
}
