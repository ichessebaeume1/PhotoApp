package de.dhbw.photoalbum.application;

import java.util.UUID;
import java.util.List;

public record PhotoView(UUID id, String title, String description, String previewRef, List<String> tags) {
    public PhotoView(UUID id, String title, String description, String previewRef) {
        this(id, title, description, previewRef, List.of());
    }

    public PhotoView {
        tags = List.copyOf(tags);
    }
}
