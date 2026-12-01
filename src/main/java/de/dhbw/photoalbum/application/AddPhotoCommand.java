package de.dhbw.photoalbum.application;

import java.util.UUID;

public record AddPhotoCommand(UUID albumId, SourceRef source, String title, String description) {}
