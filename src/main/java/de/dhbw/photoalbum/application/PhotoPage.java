package de.dhbw.photoalbum.application;

import java.util.List;

/** Eine sortierte Seite ohne Originalbilddaten. */
public record PhotoPage(List<PhotoView> previews, int offset, boolean hasMore, int totalMatches) {
    public PhotoPage {
        previews = List.copyOf(previews);
    }
}
