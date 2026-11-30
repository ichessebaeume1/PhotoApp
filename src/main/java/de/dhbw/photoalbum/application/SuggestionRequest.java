package de.dhbw.photoalbum.application;

import java.util.UUID;

/** Referenz auf ein für diesen Vorschlag ausdrücklich freigegebenes Foto. */
public record SuggestionRequest(UUID albumId, UUID photoId) {}
