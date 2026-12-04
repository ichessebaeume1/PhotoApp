package de.dhbw.photoalbum.application;

import de.dhbw.photoalbum.domain.ValidationError;
import de.dhbw.photoalbum.domain.Photo;

/** Ausschnitt für eine Vorschauseite. */
public record PhotoPageRequest(int offset, int limit, String tag) {
    public static final int MAX_LIMIT = 100;

    public PhotoPageRequest(int offset, int limit) {
        this(offset, limit, null);
    }

    public PhotoPageRequest {
        tag = tag == null || tag.isBlank() ? null : Photo.normalizeTag(tag);
        if (offset < 0) {
            throw new ValidationError("Der Startindex der Vorschauseite darf nicht negativ sein.");
        }
        if (limit < 0 || limit > MAX_LIMIT) {
            throw new ValidationError("Eine Vorschauseite darf 0 bis " + MAX_LIMIT + " Fotos anfordern.");
        }
    }
}
