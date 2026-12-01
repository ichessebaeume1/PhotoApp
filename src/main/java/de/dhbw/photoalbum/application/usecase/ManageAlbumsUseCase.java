package de.dhbw.photoalbum.application.usecase;

import de.dhbw.photoalbum.application.AlbumDetails;
import de.dhbw.photoalbum.application.AlbumSummary;
import java.util.List;
import java.util.UUID;

/** Anlegen, Lesen und Bearbeiten aktiver Alben. */
public interface ManageAlbumsUseCase {
    AlbumDetails createAlbum(String name, String description);

    List<AlbumSummary> listAlbums();

    AlbumDetails getAlbum(UUID albumId);

    AlbumDetails renameAlbum(UUID albumId, String name, long expectedVersion);

    AlbumDetails editAlbumDescription(UUID albumId, String description, long expectedVersion);
}
