package com.chipin.chipin.controller;

import com.chipin.chipin.service.AccountStatusService;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

// Adds the suspension banner to every page, so no controller has to do it itself.
@ControllerAdvice
public class StatusBannerAdvice {

    private final AccountStatusService accountStatus;

    public StatusBannerAdvice(AccountStatusService accountStatus) {
        this.accountStatus = accountStatus;
    }

    @ModelAttribute("statusBanner")
    public String statusBanner(@RequestParam(name = "currentUser", defaultValue = "Mufliha") String currentUser) {
        return accountStatus.bannerFor(currentUser);
    }
}