package com.chipin.chipin.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

public class OverdueDashboardDTO {

    private String groupId;
    private LocalDate asOfDate;
    private List<OverdueDebtViewDTO> overdueItems;
    private List<OverdueDebtViewDTO> upcomingItems;
    private List<OverdueDebtViewDTO> allActiveObligations;

    private int overdueCount;
    private int dueSoonCount;
    private int dueTodayCount;
    private BigDecimal totalOverdueAmount;
    private String totalOverdueAmountFormatted;
    private BigDecimal totalActiveOutstandingAmount;
    private String totalActiveOutstandingAmountFormatted;
    private int unreadReminderCountForUser;
    private boolean admin;

    public OverdueDashboardDTO() {}

    public OverdueDashboardDTO(String groupId,
                               LocalDate asOfDate,
                               List<OverdueDebtViewDTO> overdueItems,
                               List<OverdueDebtViewDTO> upcomingItems,
                               List<OverdueDebtViewDTO> allActiveObligations,
                               int dueSoonCount,
                               int dueTodayCount,
                               BigDecimal totalOverdueAmount,
                               BigDecimal totalActiveOutstandingAmount,
                               int unreadReminderCountForUser,
                               boolean admin) {
        this.groupId = groupId;
        this.asOfDate = asOfDate;
        this.overdueItems = overdueItems;
        this.upcomingItems = upcomingItems;
        this.allActiveObligations = allActiveObligations;
        this.overdueCount = overdueItems.size();
        this.dueSoonCount = dueSoonCount;
        this.dueTodayCount = dueTodayCount;
        this.totalOverdueAmount = totalOverdueAmount.setScale(2, RoundingMode.HALF_UP);
        this.totalOverdueAmountFormatted = "৳" + this.totalOverdueAmount.toPlainString();
        this.totalActiveOutstandingAmount = totalActiveOutstandingAmount.setScale(2, RoundingMode.HALF_UP);
        this.totalActiveOutstandingAmountFormatted = "৳" + this.totalActiveOutstandingAmount.toPlainString();
        this.unreadReminderCountForUser = unreadReminderCountForUser;
        this.admin = admin;
    }

    public String getGroupId() { return groupId; }
    public LocalDate getAsOfDate() { return asOfDate; }
    public List<OverdueDebtViewDTO> getOverdueItems() { return overdueItems; }
    public List<OverdueDebtViewDTO> getUpcomingItems() { return upcomingItems; }
    public List<OverdueDebtViewDTO> getAllActiveObligations() { return allActiveObligations; }
    public int getOverdueCount() { return overdueCount; }
    public int getDueSoonCount() { return dueSoonCount; }
    public int getDueTodayCount() { return dueTodayCount; }
    public BigDecimal getTotalOverdueAmount() { return totalOverdueAmount; }
    public String getTotalOverdueAmountFormatted() { return totalOverdueAmountFormatted; }
    public BigDecimal getTotalActiveOutstandingAmount() { return totalActiveOutstandingAmount; }
    public String getTotalActiveOutstandingAmountFormatted() { return totalActiveOutstandingAmountFormatted; }
    public int getUnreadReminderCountForUser() { return unreadReminderCountForUser; }
    public boolean isAdmin() { return admin; }
}
