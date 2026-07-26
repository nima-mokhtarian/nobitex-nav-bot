package io.github.nimamokhtarian.navbot.repository;

import io.github.nimamokhtarian.navbot.model.Member;
import io.github.nimamokhtarian.navbot.service.ManagerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Repository
@RequiredArgsConstructor
public class ExcelMemberRepository implements MemberRepository {

    private static final DataFormatter FORMATTER = new DataFormatter();
    private static final String HEADER_PHONE = "phonenumber";
    private static final String HEADER_FULL_NAME = "fullname";
    private static final String HEADER_SHARE_VALUE = "sharevalue";
    private static final String HEADER_ACTIVE = "active";
    private static final String HEADER_TELEGRAM = "telegramid";
    private static final String HEADER_DELETED = "deleted";

    private final ManagerService managerService;

    @Override
    public List<Member> findAll() {
        return loadMembers();
    }

    @Override
    public Optional<Member> findByPhoneNumber(String phoneNumber) {
        String normalized = normalizePhone(phoneNumber);
        if (!StringUtils.hasText(normalized)) {
            return Optional.empty();
        }
        return loadMembers().stream()
                .filter(member -> normalized.equals(normalizePhone(member.getPhoneNumber())))
                .findFirst();
    }

    @Override
    public Optional<Member> findByTelegramAccount(Long telegramId, String phoneNumber) {
        if (telegramId == null && !StringUtils.hasText(phoneNumber)) {
            return Optional.empty();
        }
        return loadMembers().stream()
                .filter(member -> !member.isDeleted())
                .filter(member -> matchesTelegramAccount(member, telegramId, phoneNumber))
                .findFirst();
    }

    @Override
    public void updateTelegramBinding(String phoneNumber, Long telegramId) {
        managerService.getExcelPath().ifPresent(path -> updateTelegramId(path, phoneNumber, telegramId));
    }

    @Override
    public void save(Member member) {
        if (member == null || !StringUtils.hasText(member.getPhoneNumber())) {
            log.warn("Unable to persist member with empty phone number");
            return;
        }
        Optional<String> excelPath = managerService.getExcelPath();
        if (excelPath.isEmpty()) {
            log.warn("Excel path is not configured. Cannot persist member {}", member.getPhoneNumber());
            return;
        }
        upsertMember(excelPath.get(), normalizePhone(member.getPhoneNumber()), member);
    }

    @Override
    public void markDeleted(String phoneNumber) {
        Optional<String> excelPath = managerService.getExcelPath();
        if (excelPath.isEmpty()) {
            log.warn("Excel path is not configured. Cannot mark {} as deleted", phoneNumber);
            return;
        }
        flagDeleted(excelPath.get(), phoneNumber, true);
    }

    private List<Member> loadMembers() {
        return managerService.getExcelPath()
                .map(this::readMembers)
                .orElseGet(List::of);
    }

    private List<Member> readMembers(String path) {
        List<Member> members = new ArrayList<>();
        try (FileInputStream fis = new FileInputStream(path);
             Workbook workbook = WorkbookFactory.create(fis)) {
            Sheet sheet = workbook.getNumberOfSheets() > 0 ? workbook.getSheetAt(0) : null;
            if (sheet == null) {
                return members;
            }
            Map<String, Integer> headers = resolveHeaders(sheet);
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null) {
                    continue;
                }
                Member member = toMember(row, headers);
                if (member != null) {
                    members.add(member);
                }
            }
        } catch (Exception e) {
            log.error("Failed to read member data from {}", path, e);
        }
        return members;
    }

    private Map<String, Integer> resolveHeaders(Sheet sheet) {
        Map<String, Integer> headers = new HashMap<>();
        Row headerRow = sheet.getRow(0);
        if (headerRow == null) {
            return headers;
        }
        for (Cell cell : headerRow) {
            headers.put(normalizeHeader(FORMATTER.formatCellValue(cell)), cell.getColumnIndex());
        }
        return headers;
    }

    private Member toMember(Row row, Map<String, Integer> headers) {
        String phone = normalizePhone(readCell(row, headers.get(HEADER_PHONE)));
        if (!StringUtils.hasText(phone)) {
            return null;
        }
        Member member = new Member();
        member.setPhoneNumber(phone);
        member.setFullName(readCell(row, headers.get(HEADER_FULL_NAME)));
        member.setShareValue(parseDecimal(readCell(row, headers.get(HEADER_SHARE_VALUE))));
        member.setTelegramId(parseLong(readCell(row, headers.get(HEADER_TELEGRAM))));

        String activeText = readCell(row, headers.get(HEADER_ACTIVE));
        member.setActive(!StringUtils.hasText(activeText) || Boolean.parseBoolean(activeText));
        String deletedText = readCell(row, headers.get(HEADER_DELETED));
        member.setDeleted(StringUtils.hasText(deletedText) && Boolean.parseBoolean(deletedText));
        if (member.isDeleted()) {
            member.setActive(false);
        }
        return member;
    }

    private void upsertMember(String path, String normalizedPhone, Member member) {
        if (!StringUtils.hasText(normalizedPhone)) {
            return;
        }
        try (FileInputStream fis = new FileInputStream(path);
             Workbook workbook = WorkbookFactory.create(fis)) {
            Sheet sheet = ensureSheet(workbook);
            Map<String, Integer> headers = resolveHeaders(sheet);
            ensureMandatoryHeaders(sheet, headers);
            Integer phoneIdx = headers.get(HEADER_PHONE);
            Row row = findRowByPhone(sheet, phoneIdx, normalizedPhone);
            if (row == null) {
                int rowIndex = Math.max(sheet.getLastRowNum(), 0) + 1;
                row = sheet.getRow(rowIndex);
                if (row == null) {
                    row = sheet.createRow(rowIndex);
                }
            }
            setCellValue(row, phoneIdx, normalizedPhone);
            setCellValue(row, headers.get(HEADER_FULL_NAME), member.getFullName());
            setCellValue(row, headers.get(HEADER_SHARE_VALUE), formatDecimal(member.getShareValue()));
            setCellValue(row, headers.get(HEADER_ACTIVE), Boolean.toString(member.isActive()));
            setCellValue(row, headers.get(HEADER_TELEGRAM), member.getTelegramId() != null ? member.getTelegramId().toString() : "");
            setCellValue(row, headers.get(HEADER_DELETED), Boolean.toString(member.isDeleted()));
            try (FileOutputStream fos = new FileOutputStream(path)) {
                workbook.write(fos);
            }
        } catch (Exception e) {
            log.error("Failed to persist member {} into {}", normalizedPhone, path, e);
        }
    }

    private void flagDeleted(String path, String phoneNumber, boolean deleted) {
        String normalized = normalizePhone(phoneNumber);
        if (!StringUtils.hasText(normalized)) {
            return;
        }
        try (FileInputStream fis = new FileInputStream(path);
             Workbook workbook = WorkbookFactory.create(fis)) {
            Sheet sheet = ensureSheet(workbook);
            Map<String, Integer> headers = resolveHeaders(sheet);
            ensureMandatoryHeaders(sheet, headers);
            Integer phoneIdx = headers.get(HEADER_PHONE);
            Row row = findRowByPhone(sheet, phoneIdx, normalized);
            if (row == null) {
                return;
            }
            setCellValue(row, headers.get(HEADER_DELETED), Boolean.toString(deleted));
            if (deleted) {
                setCellValue(row, headers.get(HEADER_ACTIVE), Boolean.FALSE.toString());
            }
            try (FileOutputStream fos = new FileOutputStream(path)) {
                workbook.write(fos);
            }
        } catch (Exception e) {
            log.error("Failed to set deleted flag for {} in {}", phoneNumber, path, e);
        }
    }

    private String normalizeHeader(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (char ch : raw.toCharArray()) {
            if (Character.isLetterOrDigit(ch)) {
                builder.append(Character.toLowerCase(ch));
            }
        }
        return builder.toString();
    }

    private boolean matchesTelegramAccount(Member member, Long telegramId, String phoneNumber) {
        if (member == null) {
            return false;
        }
        if (telegramId != null && member.getTelegramId() != null && telegramId.equals(member.getTelegramId())) {
            return true;
        }
        String memberPhone = normalizePhone(member.getPhoneNumber());
        String requestedPhone = normalizePhone(phoneNumber);
        return StringUtils.hasText(memberPhone) && memberPhone.equals(requestedPhone);
    }

    private String readCell(Row row, Integer index) {
        if (index == null) {
            return null;
        }
        Cell cell = row.getCell(index);
        return cell != null ? FORMATTER.formatCellValue(cell).trim() : null;
    }

    private BigDecimal parseDecimal(String value) {
        if (!StringUtils.hasText(value)) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(value.replace(",", ""));
        } catch (NumberFormatException e) {
            log.warn("Unable to parse decimal value '{}'", value);
            return BigDecimal.ZERO;
        }
    }

    private Long parseLong(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return Long.parseLong(value.replaceAll("[^0-9-]", ""));
        } catch (NumberFormatException e) {
            log.warn("Unable to parse long value '{}'", value);
            return null;
        }
    }

    private void updateTelegramId(String path, String phoneNumber, Long telegramId) {
        try (FileInputStream fis = new FileInputStream(path);
             Workbook workbook = WorkbookFactory.create(fis)) {
            Sheet sheet = ensureSheet(workbook);
            if (sheet == null) {
                return;
            }
            Map<String, Integer> headers = resolveHeaders(sheet);
            ensureMandatoryHeaders(sheet, headers);
            Integer phoneIdx = headers.get(HEADER_PHONE);
            if (phoneIdx == null) {
                return;
            }
            Integer telegramIdx = ensureHeaderColumn(sheet, headers, HEADER_TELEGRAM, "TelegramId");
            if (telegramIdx == null) {
                return;
            }
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null) {
                    continue;
                }
                String phone = normalizePhone(readCell(row, phoneIdx));
                if (StringUtils.hasText(phone) && phone.equals(normalizePhone(phoneNumber))) {
                    Cell telegramCell = row.getCell(telegramIdx);
                    if (telegramCell == null) {
                        telegramCell = row.createCell(telegramIdx);
                    }
                    telegramCell.setCellValue(telegramId != null ? telegramId.toString() : "");
                    try (FileOutputStream fos = new FileOutputStream(path)) {
                        workbook.write(fos);
                    }
                    return;
                }
            }
        } catch (Exception e) {
            log.error("Failed to update telegram id for {} in {}", phoneNumber, path, e);
        }
    }

    private Sheet ensureSheet(Workbook workbook) {
        Sheet sheet;
        if (workbook.getNumberOfSheets() == 0) {
            sheet = workbook.createSheet("Members");
        } else {
            sheet = workbook.getSheetAt(0);
        }
        if (sheet.getRow(0) == null) {
            sheet.createRow(0);
        }
        return sheet;
    }

    private void ensureMandatoryHeaders(Sheet sheet, Map<String, Integer> headers) {
        ensureHeaderColumn(sheet, headers, HEADER_PHONE, "PhoneNumber");
        ensureHeaderColumn(sheet, headers, HEADER_FULL_NAME, "FullName");
        ensureHeaderColumn(sheet, headers, HEADER_SHARE_VALUE, "ShareValue");
        ensureHeaderColumn(sheet, headers, HEADER_ACTIVE, "Active");
        ensureHeaderColumn(sheet, headers, HEADER_TELEGRAM, "TelegramId");
        ensureHeaderColumn(sheet, headers, HEADER_DELETED, "Deleted");
    }

    private Integer ensureHeaderColumn(Sheet sheet, Map<String, Integer> headers, String key, String headerTitle) {
        Integer index = headers.get(key);
        if (index != null) {
            return index;
        }
        Row headerRow = sheet.getRow(0);
        if (headerRow == null) {
            headerRow = sheet.createRow(0);
        }
        int newIndex = headerRow.getLastCellNum();
        if (newIndex < 0) {
            newIndex = headerRow.getPhysicalNumberOfCells();
        }
        Cell headerCell = headerRow.createCell(newIndex);
        headerCell.setCellValue(headerTitle);
        headers.put(key, newIndex);
        return newIndex;
    }

    private Row findRowByPhone(Sheet sheet, Integer phoneIdx, String normalizedPhone) {
        if (sheet == null || phoneIdx == null) {
            return null;
        }
        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) {
                continue;
            }
            String phone = normalizePhone(readCell(row, phoneIdx));
            if (StringUtils.hasText(phone) && phone.equals(normalizedPhone)) {
                return row;
            }
        }
        return null;
    }

    private void setCellValue(Row row, Integer index, String value) {
        if (row == null || index == null) {
            return;
        }
        Cell cell = row.getCell(index);
        if (cell == null) {
            cell = row.createCell(index);
        }
        cell.setCellValue(value != null ? value : "");
    }

    private String formatDecimal(BigDecimal value) {
        return value != null ? value.toPlainString() : "";
    }

    private String normalizePhone(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        return StringUtils.hasText(digits) ? digits : null;
    }
}
