package io.github.nimamokhtarian.navbot.service;

import io.github.nimamokhtarian.navbot.model.CancellationRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class PendingRequestService {

    private final Map<String, CancellationRequest> pendingRequests = new ConcurrentHashMap<>();

    public CancellationRequest register(String phoneNumber, Long chatId) {
        String key = requirePhoneKey(phoneNumber);
        CancellationRequest request = CancellationRequest.builder()
                .phoneNumber(key)
                .chatId(chatId)
                .requestedAt(Instant.now())
                .build();
        pendingRequests.put(key, request);
        return request;
    }

    public Optional<CancellationRequest> resolve(String phoneNumber) {
        if (!StringUtils.hasText(phoneNumber)) {
            return Optional.empty();
        }
        return Optional.ofNullable(pendingRequests.remove(phoneNumber));
    }

    public boolean hasPending(String phoneNumber) {
        if (!StringUtils.hasText(phoneNumber)) {
            return false;
        }
        return pendingRequests.containsKey(phoneNumber);
    }

    public java.util.List<CancellationRequest> listPendingRequests() {
        return java.util.List.copyOf(pendingRequests.values());
    }

    private String requirePhoneKey(String phoneNumber) {
        if (!StringUtils.hasText(phoneNumber)) {
            throw new IllegalArgumentException("phoneNumber must not be blank");
        }
        return phoneNumber;
    }
}
