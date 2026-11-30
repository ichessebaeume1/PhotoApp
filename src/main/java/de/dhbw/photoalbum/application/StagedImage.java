package de.dhbw.photoalbum.application;

import java.util.UUID;

/** Opaker Verweis auf einen unveränderlichen Import-Snapshot. */
public record StagedImage(UUID token) {}
