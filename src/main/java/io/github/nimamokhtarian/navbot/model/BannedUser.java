package io.github.nimamokhtarian.navbot.model;

import lombok.Builder;

import java.time.Instant;

@Builder
public record BannedUser(
        Long chatId,
        Long telegramId,
        String username,
        String phoneNumber,
        Instant bannedAt
) {
}
