package io.github.nimamokhtarian.navbot.model;

import lombok.Builder;

import java.time.Instant;

@Builder
public record CancellationRequest(String phoneNumber, Long chatId, Instant requestedAt) {
}
