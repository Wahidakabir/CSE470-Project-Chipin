package com.chipin.chipin.controller;

import com.chipin.chipin.service.AccountStatusService;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

// Adds the suspension banner to every page, for the logged-in member only.
@ControllerAdvice
public class StatusBannerAdvice {

    private final AccountStatusService accountStatus;

    public StatusBannerAdvice(AccountStatusService accountStatus) {
        this.accountStatus = accountStatus;
    }

    @ModelAttribute("statusBanner")
    public String statusBanner(HttpSession session) {
        Object name = session.getAttribute(CurrentUserAdvice.SESSION_DISPLAY_NAME);
        return name == null ? null : accountStatus.bannerFor(name.toString());
    }
}