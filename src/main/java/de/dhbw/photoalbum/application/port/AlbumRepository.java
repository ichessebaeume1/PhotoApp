package de.dhbw.photoalbum.application.port;

import de.dhbw.photoalbum.application.AlbumSummary;
import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.PersistenceError;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.Photo;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface AlbumRepository {
    /**
     * Liefert eine isolierte Arbeitskopie einschließlich gelöschter Alben.
     * @throws AlbumNotFound wenn die ID unbekannt ist
     * @throws PersistenceError bei einem Lesefehler
     */
    Album findById(UUID albumId);

    /** Liefert ausschließlich aktive Alben ohne Bilddaten. */
    List<AlbumSummary> findAll();

    default Optional<Photo> findReusablePhotoByHash(String hash) {
        return Optional.empty();
    }

    default void sharePhoto(Photo photo) {
        throw new UnsupportedOperationException();
    }

    /** Aktualisiert gemeinsame Metadaten; liefert false bei einem nicht geteilten Foto. */
    default boolean updateSharedPhoto(Photo photo) {
        return false;
    }

    /**
     * Serialisiert Namensprüfung und -änderung über alle Alben hinweg, auch zwischen
     * mehreren Prozessen. Aufrufer halten diese Sperre bis nach dem Speichern.
     */
    <T> T withAlbumNameLock(Supplier<T> operation);

    /** Sperrt Änderungen über die gesamte Operation, auch prozessübergreifend. */
    <T> T withAlbumLock(UUID albumId, Supplier<T> operation);

    /**
     * Speichert atomar einschließlich der aktuellen Albumversion.
     * Der Aufrufer hält die Albumsperre vom Laden bis zum Schreiben.
     * @throws PersistenceError wenn das Speichern vor dem Commit scheitert
     */
    void save(Album album);
}
