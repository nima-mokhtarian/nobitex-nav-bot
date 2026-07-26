package io.github.nimamokhtarian.navbot.model;

import java.time.Instant;

public record ActionLogEntry(
        Instant timestamp,
        String actorType,
        Long actorId,
        String action,
        String details
) {
}
