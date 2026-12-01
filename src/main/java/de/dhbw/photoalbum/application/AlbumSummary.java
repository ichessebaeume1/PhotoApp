package de.dhbw.photoalbum.application;

import java.util.UUID;

public record AlbumSummary(UUID id, String name, int photoCount, long version) {}
