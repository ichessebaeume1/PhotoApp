package de.dhbw.photoalbum.application;

import de.dhbw.photoalbum.domain.ValidationError;

/** Ausschnitt für eine Vorschauseite. */
public record PhotoPageRequest(int offset, int limit) {
    public static final int MAX_LIMIT = 100;

    public PhotoPageRequest {
        if (offset < 0) {
            throw new ValidationError("Der Startindex der Vorschauseite darf nicht negativ sein.");
        }
        if (limit < 0 || limit > MAX_LIMIT) {
            throw new ValidationError("Eine Vorschauseite darf 0 bis " + MAX_LIMIT + " Fotos anfordern.");
        }
    }
}
