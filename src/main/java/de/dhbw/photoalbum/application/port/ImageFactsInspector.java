package de.dhbw.photoalbum.application.port;

import de.dhbw.photoalbum.application.StagedImage;
import de.dhbw.photoalbum.application.error.InspectionError;
import de.dhbw.photoalbum.domain.ImageFacts;

public interface ImageFactsInspector {
    /**
     * Ermittelt Größe und tatsächliches Format des Snapshots.
     * @throws InspectionError wenn der Snapshot nicht gelesen werden kann
     */
    ImageFacts inspect(StagedImage staged);
}
