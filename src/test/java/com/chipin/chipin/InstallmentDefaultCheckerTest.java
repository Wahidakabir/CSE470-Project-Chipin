package com.chipin.chipin;

import com.chipin.chipin.model.InstallmentItemStatus;
import com.chipin.chipin.model.InstallmentPlan;
import com.chipin.chipin.model.InstallmentPlanStatus;
import com.chipin.chipin.model.InstallmentScheduleItem;
import com.chipin.chipin.model.TrustEventType;
import com.chipin.chipin.repository.InstallmentScheduleItemRepository;
import com.chipin.chipin.service.InstallmentDefaultChecker;
import com.chipin.chipin.service.TrustService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class InstallmentDefaultCheckerTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);

    private InstallmentScheduleItem item(InstallmentPlanStatus planStatus) {
        InstallmentPlan plan = new InstallmentPlan();
        plan.setId(3L);
        plan.setGroupId("group_01");
        plan.setFromUserId("Afifa");
        plan.setToUserId("Mufliha");
        plan.setStatus(planStatus);

        InstallmentScheduleItem item = new InstallmentScheduleItem();
        item.setId(7L);
        item.setPlan(plan);
        item.setInstallmentNumber(2);
        item.setDueDate(LocalDate.of(2026, 10, 1));
        return item;
    }

    @Test
    void anOverdueItemOfAnActivePlanRecordsADefault() {
        InstallmentScheduleItemRepository items = mock(InstallmentScheduleItemRepository.class);
        TrustService trust = mock(TrustService.class);
        when(items.findByStatusAndDueDateBefore(eq(InstallmentItemStatus.PENDING), any()))
                .thenReturn(List.of(item(InstallmentPlanStatus.ACTIVE)));

        new InstallmentDefaultChecker(items, trust, 30).checkDefaults(TODAY);

        verify(trust).recordEvent(eq("group_01"), eq("Afifa"), eq(TrustEventType.INSTALLMENT_DEFAULTED),
                anyString(), eq("INSTALLMENT_ITEM"), eq(7L));
    }

    @Test
    void itemsOfPlansThatAreNoLongerActiveAreIgnored() {
        InstallmentScheduleItemRepository items = mock(InstallmentScheduleItemRepository.class);
        TrustService trust = mock(TrustService.class);
        when(items.findByStatusAndDueDateBefore(eq(InstallmentItemStatus.PENDING), any()))
                .thenReturn(List.of(item(InstallmentPlanStatus.CANCELLED)));

        new InstallmentDefaultChecker(items, trust, 30).checkDefaults(TODAY);

        verify(trust, never()).recordEvent(any(), any(), any(), any(), any(), any());
    }
}