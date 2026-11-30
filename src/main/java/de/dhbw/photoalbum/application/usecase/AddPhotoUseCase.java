package de.dhbw.photoalbum.application.usecase;

import de.dhbw.photoalbum.application.AddPhotoCommand;
import de.dhbw.photoalbum.application.PhotoView;
import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.PersistenceError;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.domain.AlbumFull;
import de.dhbw.photoalbum.domain.DuplicatePhoto;
import de.dhbw.photoalbum.domain.ValidationError;

public interface AddPhotoUseCase {
    /**
     * Importiert ein Foto. Mehrfachimport kann diesen Anwendungsfall je Datei aufrufen.
     * @throws AlbumNotFound wenn das Zielalbum nicht aktiv oder unbekannt ist
     * @throws ValidationError bei ungültiger Quelle oder ungültigen Metadaten
     * @throws DuplicatePhoto bei schon vorhandenem Inhalt im Zielalbum
     * @throws AlbumFull wenn das Zielalbum keine freien Plätze hat
     * @throws StorageError bei einem Dateizugriffsfehler
     * @throws PersistenceError wenn die Metadaten nicht gespeichert werden können
     */
    PhotoView addPhoto(AddPhotoCommand command);
}
