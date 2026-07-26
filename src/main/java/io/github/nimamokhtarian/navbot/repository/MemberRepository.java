package io.github.nimamokhtarian.navbot.repository;

import io.github.nimamokhtarian.navbot.model.Member;

import java.util.List;
import java.util.Optional;

public interface MemberRepository {
    List<Member> findAll();

    Optional<Member> findByPhoneNumber(String phoneNumber);

    Optional<Member> findByTelegramAccount(Long telegramId, String phoneNumber);

    void save(Member member);

    void markDeleted(String phoneNumber);

    void updateTelegramBinding(String phoneNumber, Long telegramId);
}
