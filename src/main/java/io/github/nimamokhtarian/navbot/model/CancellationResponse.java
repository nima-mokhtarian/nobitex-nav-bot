package io.github.nimamokhtarian.navbot.model;

import lombok.Builder;

@Builder
public record CancellationResponse(String userMessage, Member member, boolean sentToManager) {
}
