package io.github.nimamokhtarian.navbot.service;

import io.github.nimamokhtarian.navbot.config.NobitexProperties;
import io.github.nimamokhtarian.navbot.model.CancellationRequest;
import io.github.nimamokhtarian.navbot.model.CancellationResponse;
import io.github.nimamokhtarian.navbot.model.Member;
import io.github.nimamokhtarian.navbot.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.time.Instant;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class BoxService {

    private static final DecimalFormat SHARE_UNIT_FORMAT = new DecimalFormat("#,##0.####");
    private static final DecimalFormat SHARE_VALUE_DECIMAL_FORMAT = new DecimalFormat("#,##0.##");
    private static final int SHARE_VALUE_SCALE = 8;

    private final NobitexClient nobitexClient;
    private final NobitexProperties nobitexProperties;
    private final MemberRepository memberRepository;
    private final ManagerService managerService;
    private final PendingRequestService pendingRequestService;
    private final ActionLogService actionLogService;

    public String getWalletBalance() {
        return nobitexClient.fetchWalletBalance()
                .map(value -> "Current wallet balance for %s: %s".formatted(
                        nobitexProperties.getCurrency(),
                        SHARE_UNIT_FORMAT.format(value)))
                .orElse("Unable to retrieve wallet balance from Nobitex right now. Please try again later.");
    }

    public String getUserShare(Long telegramId, String phoneArgument, boolean requesterIsManager) {
        if (managerService.getExcelPath().isEmpty()) {
            return "Member registry is not configured yet. Please contact the manager.";
        }
        Optional<Member> memberOpt = resolveMember(telegramId, phoneArgument, requesterIsManager);
        if (memberOpt.isEmpty()) {
            if (StringUtils.hasText(phoneArgument) && requesterIsManager) {
                return "No subscription found for the provided phone number.";
            }
            return "Unable to identify your subscription. Please share your registered phone contact with the bot.";
        }
        Member member = memberOpt.get();
        if (member.isDeleted()) {
            return "Your subscription has been removed. Please contact the manager for details.";
        }
        if (!member.isActive()) {
            return "Your subscription is inactive. Please contact the manager for more information.";
        }
        BigDecimal memberShares = Optional.ofNullable(member.getShareValue()).orElse(BigDecimal.ZERO);
        if (memberShares.compareTo(BigDecimal.ZERO) <= 0) {
            return "Your share units are not configured. Please contact the manager.";
        }

        Optional<BigDecimal> estimatedValue = calculateEstimatedValue(memberShares);
        String shareUnitsText = SHARE_UNIT_FORMAT.format(memberShares);

        return estimatedValue
                .map(value -> "You own %s share units. Estimated share value: %s %s."
                        .formatted(
                                shareUnitsText,
                                SHARE_VALUE_DECIMAL_FORMAT.format(value),
                                nobitexProperties.getCurrency())).orElseGet(() -> "You own %s share units. Estimated share value is unavailable right now.".formatted(shareUnitsText));
    }

    public CancellationResponse requestCancel(Long telegramId,
                                              Long chatId,
                                              String phoneArgument,
                                              boolean requesterIsManager) {
        if (managerService.getExcelPath().isEmpty()) {
            return CancellationResponse.builder()
                    .userMessage("Member registry is not configured yet. Please contact the manager.")
                    .sentToManager(false)
                    .build();
        }
        Optional<Member> memberOpt = resolveMember(telegramId, phoneArgument, requesterIsManager);
        if (memberOpt.isEmpty()) {
            return CancellationResponse.builder()
                    .userMessage("Unable to locate your subscription. Please share your registered phone contact.")
                    .sentToManager(false)
                    .build();
        }
        Member member = memberOpt.get();
        if (member.isDeleted()) {
            return CancellationResponse.builder()
                    .userMessage("Your subscription has already been removed.")
                    .sentToManager(false)
                    .build();
        }
        if (!member.isActive()) {
            return CancellationResponse.builder()
                    .userMessage("Your subscription is already inactive.")
                    .sentToManager(false)
                    .build();
        }
        String phoneKey = normalizePhone(member.getPhoneNumber());
        if (!StringUtils.hasText(phoneKey)) {
            return CancellationResponse.builder()
                    .userMessage("Your subscription record is missing a valid phone number. Please contact the manager.")
                    .sentToManager(false)
                    .build();
        }
        if (pendingRequestService.hasPending(phoneKey)) {
            return CancellationResponse.builder()
                    .userMessage("We already have a pending cancellation request for this phone number.")
                    .sentToManager(false)
                    .build();
        }
        CancellationRequest registered = pendingRequestService.register(phoneKey, chatId);
        actionLogService.recordMemberAction(chatId, "CANCELLATION_REQUEST",
                "phone=%s requestedAt=%s".formatted(phoneKey, registered.requestedAt()));
        return CancellationResponse.builder()
                .userMessage("Your cancellation request has been submitted to the manager.")
                .member(member)
                .sentToManager(true)
                .build();
    }

    public String confirmCancellation(Long managerChatId, String phoneNumber) {
        String normalized = normalizePhone(phoneNumber);
        if (!StringUtils.hasText(normalized)) {
            return "Usage: /confirm_cancel <phoneNumber>";
        }
        Optional<Member> memberOpt = memberRepository.findByPhoneNumber(normalized);
        if (memberOpt.isEmpty()) {
            return "No member found with phone number %s.".formatted(phoneNumber);
        }
        memberRepository.markDeleted(normalized);
        Instant approval = Instant.now();
        actionLogService.recordAdminAction(managerChatId, "CANCELLATION_APPROVED",
                "phone=%s approvedAt=%s".formatted(normalized, approval));
        return "Subscription marked as deleted for phone %s.".formatted(phoneNumber);
    }

    public Optional<Long> consumePendingRequestChatId(String phoneNumber) {
        String normalized = normalizePhone(phoneNumber);
        if (!StringUtils.hasText(normalized)) {
            return Optional.empty();
        }
        return pendingRequestService.resolve(normalized)
                .map(CancellationRequest::chatId);
    }

    public String getPendingCancellationRequests() {
        var pending = pendingRequestService.listPendingRequests();
        if (pending.isEmpty()) {
            return "No pending cancellation requests.";
        }
        StringBuilder builder = new StringBuilder("Pending cancellation requests:\n");
        int index = 1;
        for (CancellationRequest request : pending) {
            String phone = request.phoneNumber();
            builder.append(index++).append(". Phone: ").append(phone != null ? phone : "Unknown");
            memberRepository.findByPhoneNumber(phone)
                    .ifPresent(member -> {
                        if (StringUtils.hasText(member.getFullName())) {
                            builder.append(" | Name: ").append(member.getFullName());
                        }
                        if (member.getShareValue() != null) {
                            builder.append(" | Shares: ").append(SHARE_UNIT_FORMAT.format(member.getShareValue()));
                        }
                    });
            builder.append("\n");
        }
        return builder.toString().trim();
    }

    public String getMemberList() {
        var members = memberRepository.findAll();
        if (members.isEmpty()) {
            return "Member list is empty. Upload the roster to get started.";
        }
        StringBuilder builder = new StringBuilder("Current members:\n");
        int index = 1;
        for (Member member : members) {
            String name = StringUtils.hasText(member.getFullName()) ? member.getFullName() : "Unnamed";
            String phone = StringUtils.hasText(member.getPhoneNumber()) ? member.getPhoneNumber() : "Unknown";
            String shares = member.getShareValue() != null
                    ? SHARE_UNIT_FORMAT.format(member.getShareValue())
                    : "0";
            builder.append(index++)
                    .append(". ")
                    .append(name)
                    .append(" | Phone: ").append(phone)
                    .append(" | Shares: ").append(shares)
                    .append(" | Status: ").append(member.status());
            if (member.getTelegramId() != null) {
                builder.append(" | Telegram: ").append(member.getTelegramId());
            }
            builder.append("\n");
        }
        return builder.toString().trim();
    }

    public String addMember(String phoneNumber, String fullName, BigDecimal shareValue) {
        if (managerService.getExcelPath().isEmpty()) {
            return "Member registry is not configured yet. Please upload the roster first.";
        }
        if (!StringUtils.hasText(phoneNumber) || shareValue == null || shareValue.compareTo(BigDecimal.ZERO) <= 0) {
            return "Usage: /add_member <phoneNumber> <shareValue> <fullName>";
        }
        String normalized = normalizePhone(phoneNumber);
        if (!StringUtils.hasText(normalized)) {
            return "Invalid phone number provided.";
        }
        Optional<Member> existingOpt = memberRepository.findByPhoneNumber(normalized);
        Member member = existingOpt.orElseGet(Member::new);
        member.setPhoneNumber(normalized);
        member.setFullName(StringUtils.hasText(fullName) ? fullName : member.getFullName());
        member.setShareValue(shareValue);
        member.setActive(true);
        member.setDeleted(false);
        memberRepository.save(member);
        return existingOpt.isPresent()
                ? "Member %s updated successfully.".formatted(normalized)
                : "Member %s added successfully.".formatted(normalized);
    }

    public String removeMember(String phoneNumber) {
        if (managerService.getExcelPath().isEmpty()) {
            return "Member registry is not configured yet. Please upload the roster first.";
        }
        String normalized = normalizePhone(phoneNumber);
        if (!StringUtils.hasText(normalized)) {
            return "Usage: /remove_member <phoneNumber>";
        }
        Optional<Member> existingOpt = memberRepository.findByPhoneNumber(normalized);
        if (existingOpt.isEmpty()) {
            return "No member found with phone number %s.".formatted(phoneNumber);
        }
        if (existingOpt.get().isDeleted()) {
            return "Member %s is already marked as deleted.".formatted(phoneNumber);
        }
        memberRepository.markDeleted(normalized);
        return "Member %s tagged as deleted.".formatted(phoneNumber);
    }

    private Optional<Member> resolveMember(Long telegramId, String phoneArgument, boolean requesterIsManager) {
        if (requesterIsManager && StringUtils.hasText(phoneArgument)) {
            return memberRepository.findByPhoneNumber(phoneArgument);
        }
        String phoneFallback = requesterIsManager ? phoneArgument : null;
        if (telegramId == null) {
            return Optional.empty();
        }
        return memberRepository.findByTelegramAccount(telegramId, phoneFallback);
    }

    private Optional<BigDecimal> calculateEstimatedValue(BigDecimal memberShares) {
        BigDecimal totalShares = calculateTotalActiveShares();
        if (totalShares.compareTo(BigDecimal.ZERO) <= 0) {
            return Optional.empty();
        }
        Optional<BigDecimal> walletBalanceOpt = nobitexClient.fetchWalletBalance();
        if (walletBalanceOpt.isEmpty()) {
            return Optional.empty();
        }
        BigDecimal walletBalance = walletBalanceOpt.get();
        BigDecimal estimatedValue = walletBalance.multiply(memberShares)
                .divide(totalShares, SHARE_VALUE_SCALE, RoundingMode.HALF_UP);
        return Optional.of(estimatedValue);
    }

    private BigDecimal calculateTotalActiveShares() {
        return memberRepository.findAll().stream()
                .filter(member -> member.isActive() && !member.isDeleted())
                .map(member -> Optional.ofNullable(member.getShareValue()).orElse(BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String normalizePhone(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        return StringUtils.hasText(digits) ? digits : null;
    }
}
