package io.github.nimamokhtarian.navbot.model;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class Member {
    private String phoneNumber;
    private String fullName;
    private BigDecimal shareValue;
    private Long telegramId;
    private boolean active;
    private boolean deleted;

    public String status() {
        if (deleted) {
            return "Deleted";
        }
        if (active) {
            return "Active";
        }
        return "Inactive";
    }
}
