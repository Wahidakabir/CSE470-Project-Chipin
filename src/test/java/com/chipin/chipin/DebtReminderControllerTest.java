package com.chipin.chipin;

import com.chipin.chipin.controller.DebtReminderApiController;
import com.chipin.chipin.controller.DebtReminderController;
import com.chipin.chipin.dto.OverdueDashboardDTO;
import com.chipin.chipin.model.DebtReminder;
import com.chipin.chipin.model.DebtReminderType;
import com.chipin.chipin.model.ReminderDeliveryStatus;
import com.chipin.chipin.model.ReminderTargetType;
import com.chipin.chipin.service.DebtReminderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class DebtReminderControllerTest {

    private DebtReminderService reminderService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        reminderService = mock(DebtReminderService.class);

        when(reminderService.getPreDeadlineDays()).thenReturn(3);
        when(reminderService.getOverdueRepeatDays()).thenReturn(3);
        when(reminderService.getDefaultDueDays()).thenReturn(7);
        when(reminderService.currentLocalDate()).thenReturn(LocalDate.of(2026, 6, 15));

        OverdueDashboardDTO emptyDash = new OverdueDashboardDTO(
                "group_01", LocalDate.of(2026, 6, 15),
                List.of(), List.of(), List.of(),
                0, 0, BigDecimal.ZERO, BigDecimal.ZERO, 0, false);
        when(reminderService.getOverdueDashboard(anyString(), anyString(), any())).thenReturn(emptyDash);
        when(reminderService.getAuthorizedReminderHistory(anyString(), anyString(), any())).thenReturn(List.of());

        mvc = MockMvcBuilders.standaloneSetup(
                new DebtReminderController(reminderService),
                new DebtReminderApiController(reminderService)
        ).setViewResolvers(new org.springframework.web.servlet.view.InternalResourceViewResolver("/templates/", ".html"))
                .build();
    }

    @Test
    void apiDashboardAndForbiddenAndConflictStatusCodesMappedCorrectly() throws Exception {
        mvc.perform(get("/api/reminders/dashboard")
                        .param("currentUser", "Mufliha"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value("group_01"));

        when(reminderService.getOverdueDashboard(eq("group_99"), eq("Mufliha"), any()))
                .thenThrow(new SecurityException("Unauthorized cross-group access"));

        mvc.perform(get("/api/reminders/dashboard")
                        .param("groupId", "group_99")
                        .param("currentUser", "Mufliha"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        when(reminderService.assignDueDate(anyString(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenThrow(new IllegalStateException("No unpaid debt exists"));

        mvc.perform(put("/api/reminders/due-dates")
                        .param("currentUser", "Afifa")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromUserId\":\"Mufliha\",\"toUserId\":\"Afifa\",\"dueDate\":\"2026-06-20\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void mvcViewAndAcknowledgeDelegateToService() throws Exception {
        mvc.perform(get("/reminders").param("currentUser", "Mufliha"))
                .andExpect(status().isOk())
                .andExpect(view().name("reminders"))
                .andExpect(model().attributeExists("dashboard", "history", "assignForm"));

        DebtReminder ack = new DebtReminder();
        ack.setId(5L);
        ack.setGroupId("group_01");
        ack.setTargetType(ReminderTargetType.DEBT_PAIR);
        ack.setTargetId(1L);
        ack.setDebtorUserId("Mufliha");
        ack.setCreditorUserId("Afifa");
        ack.setReminderType(DebtReminderType.OVERDUE_INITIAL);
        ack.setDeliveryStatus(ReminderDeliveryStatus.ACKNOWLEDGED);
        ack.setDueDateSnapshot(LocalDate.of(2026, 6, 10));
        ack.setDaysOverdueAtSend(1L);
        ack.setOriginalAmountSnapshot(new BigDecimal("500.00"));
        ack.setRemainingAmountSnapshot(new BigDecimal("500.00"));
        ack.setMessage("Overdue");
        ack.setCreatedAt(LocalDateTime.of(2026, 6, 11, 8, 0));
        ack.setAcknowledgedAt(LocalDateTime.of(2026, 6, 11, 9, 0));

        when(reminderService.acknowledgeReminder("group_01", 5L, "Mufliha")).thenReturn(ack);

        mvc.perform(post("/reminders/5/acknowledge").param("currentUser", "Mufliha"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/reminders?currentUser=Mufliha"))
                .andExpect(flash().attributeExists("successMessage"));
    }

    @Test
    void mvcRedirects_urlEncodeSpecialCharactersInCurrentUser() throws Exception {
        String specialUser = "Afifa & Co/Test";

        // Validation error path uses RedirectAttributes encoding
        mvc.perform(post("/reminders/due-dates")
                        .param("currentUser", specialUser)
                        .param("fromUserId", "Mufliha")
                        .param("toUserId", "Afifa"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/reminders?currentUser=Afifa+%26+Co%2FTest"))
                .andExpect(flash().attributeExists("errorMessage"));

        // Manual run path encodes query parameter cleanly
        when(reminderService.processReminders("group_01", null)).thenReturn(List.of());
        mvc.perform(post("/reminders/run").param("currentUser", specialUser))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/reminders?currentUser=Afifa+%26+Co%2FTest"))
                .andExpect(flash().attributeExists("successMessage"));
        verify(reminderService).authorizeGroupMember("group_01", specialUser);
        verify(reminderService).processReminders("group_01", null);
    }

    @Test
    void manualScan_authorizesBeforeProcessing_andAliasPathWorksConsistently() throws Exception {
        when(reminderService.authorizeGroupMember("group_01", "Outsider"))
                .thenThrow(new SecurityException("Access denied: outsider"));

        mvc.perform(post("/reminders/run").param("currentUser", "Outsider"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/reminders?currentUser=Outsider"))
                .andExpect(flash().attribute("errorMessage", "Access denied: outsider"));
        verify(reminderService, never()).processReminders(anyString(), any());

        DebtReminder created = new DebtReminder();
        created.setId(99L);
        when(reminderService.authorizeGroupMember("group_01", "Afifa")).thenReturn("Afifa");
        when(reminderService.processReminders("group_01", null)).thenReturn(List.of(created));

        mvc.perform(post("/reminders/run-due-check").param("currentUser", "Afifa"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/reminders?currentUser=Afifa"))
                .andExpect(flash().attribute("successMessage",
                        "Smart reminder scan completed: 1 new reminder(s) created."));
    }
}
