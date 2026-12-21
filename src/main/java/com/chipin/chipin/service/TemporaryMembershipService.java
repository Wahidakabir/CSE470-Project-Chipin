package com.chipin.chipin.service;

import com.chipin.chipin.model.TemporaryMembership;
import com.chipin.chipin.repository.TemporaryMembershipRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

@Service
public class TemporaryMembershipService {

    private final TemporaryMembershipRepository repository;

    public TemporaryMembershipService(TemporaryMembershipRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public List<TemporaryMembership> getMemberships(String groupId) {
        List<TemporaryMembership> list = repository.findByGroupIdOrderByIdDesc(groupId);
        LocalDate today = LocalDate.now();
        for (TemporaryMembership m : list) {
            if ("ACTIVE".equalsIgnoreCase(m.getStatus()) && m.getEndDate() != null && m.getEndDate().isBefore(today)) {
                m.setStatus("ARCHIVED");
                repository.save(m);
            }
        }
        return list;
    }

    @Transactional
    public TemporaryMembership addTemporaryMember(String groupId, String memberName, String eventLabel,
                                                  LocalDate startDate, LocalDate endDate, BigDecimal initialBalance) {
        if (memberName == null || memberName.isBlank()) {
            throw new IllegalArgumentException("Guest member name is required.");
        }
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("Start and end dates are required.");
        }
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("End date cannot be before start date.");
        }
        TemporaryMembership m = new TemporaryMembership();
        m.setGroupId(groupId);
        m.setMemberName(memberName.trim());
        m.setEventLabel(eventLabel == null || eventLabel.isBlank() ? "Group Trip / Event" : eventLabel.trim());
        m.setStartDate(startDate);
        m.setEndDate(endDate);
        BigDecimal bal = initialBalance != null ? initialBalance : BigDecimal.ZERO;
        m.setFinalBalance(bal.setScale(2, RoundingMode.HALF_UP));
        m.setStatus(endDate.isBefore(LocalDate.now()) ? "ARCHIVED" : "ACTIVE");
        return repository.save(m);
    }

    @Transactional
    public void updateBalanceAndArchive(Long id, String groupId, BigDecimal finalBalance, boolean archiveNow) {
        TemporaryMembership m = repository.findById(id)
                .filter(t -> groupId.equals(t.getGroupId()))
                .orElseThrow(() -> new IllegalArgumentException("Temporary membership not found: " + id));
        if (finalBalance != null) {
            m.setFinalBalance(finalBalance.setScale(2, RoundingMode.HALF_UP));
        }
        if (archiveNow) {
            m.setStatus("ARCHIVED");
        }
        repository.save(m);
    }
}