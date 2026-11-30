package de.dhbw.photoalbum.application;

import java.util.List;
import java.util.UUID;

/** Eine sortierte Seite ohne Originalbilddaten. */
public record PhotoPage(List<Preview> previews, int offset, boolean hasMore) {
    public PhotoPage {
        previews = List.copyOf(previews);
    }

    public record Preview(UUID photoId, String previewRef) {}
}
