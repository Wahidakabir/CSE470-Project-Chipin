package com.chipin.chipin.service;

import com.chipin.chipin.model.InstallmentItemStatus;
import com.chipin.chipin.model.InstallmentPlan;
import com.chipin.chipin.model.InstallmentPlanStatus;
import com.chipin.chipin.model.InstallmentScheduleItem;
import com.chipin.chipin.model.TrustEventType;
import com.chipin.chipin.repository.InstallmentScheduleItemRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * Feature 17: records a defaulted installment when an item is still unpaid more than
 * chipin.trust.default-after-days after its due date. The installment itself is not changed,
 * so a late payment can still be recorded later. Repeat runs do not count the default twice.
 */
@Component
public class InstallmentDefaultChecker {

    private final InstallmentScheduleItemRepository itemRepository;
    private final TrustService trustService;
    private final int graceDays;

    public InstallmentDefaultChecker(InstallmentScheduleItemRepository itemRepository,
                                     TrustService trustService,
                                     @Value("${chipin.trust.default-after-days:30}") int graceDays) {
        this.itemRepository = itemRepository;
        this.trustService = trustService;
        this.graceDays = graceDays;
    }

    // Runs every day at 03:30. The plan is loaded lazily, so the whole run needs one transaction.
    @Scheduled(cron = "${chipin.trust.default-check-cron:0 30 3 * * *}")
    @Transactional
    public void runDaily() {
        checkDefaults(LocalDate.now());
    }

    @Transactional
    public void checkDefaults(LocalDate today) {
        LocalDate cutoff = today.minusDays(graceDays);
        List<InstallmentScheduleItem> overdue =
                itemRepository.findByStatusAndDueDateBefore(InstallmentItemStatus.PENDING, cutoff);

        for (InstallmentScheduleItem item : overdue) {
            InstallmentPlan plan = item.getPlan();
            if (plan.getStatus() != InstallmentPlanStatus.ACTIVE) {
                continue;
            }
            trustService.recordEvent(
                    plan.getGroupId(),
                    plan.getFromUserId(),
                    TrustEventType.INSTALLMENT_DEFAULTED,
                    "Installment #" + item.getInstallmentNumber() + " of plan #" + plan.getId()
                            + " was still unpaid " + graceDays + " days after its due date "
                            + item.getDueDate() + ".",
                    "INSTALLMENT_ITEM",
                    item.getId());
        }
    }
}