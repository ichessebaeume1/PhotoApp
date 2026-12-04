package de.dhbw.photoalbum.application;

import java.util.UUID;

public record PhotoView(UUID id, String title, String description, String previewRef) {}
