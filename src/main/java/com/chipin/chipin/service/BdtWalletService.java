package com.chipin.chipin.service;

import com.chipin.chipin.model.BdtWalletEntry;
import com.chipin.chipin.repository.BdtWalletEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

// Feature 19: the in-app BDT balance. Entries are only added, never edited or deleted.
@Service
public class BdtWalletService {

    private final BdtWalletEntryRepository entries;

    public BdtWalletService(BdtWalletEntryRepository entries) {
        this.entries = entries;
    }

    @Transactional(readOnly = true)
    public BigDecimal balanceOf(String userId) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (BdtWalletEntry e : entries.findByUserIdOrderByIdDesc(userId)) {
            total = total.add(e.getAmountBdt());
        }
        return total;
    }

    // Only a positive amount can be added. There is no method that takes BDT back into credits.
    @Transactional
    public BdtWalletEntry post(String userId, BigDecimal amount, String reason, Long sourceId) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Only a positive BDT amount can be added.");
        }
        BdtWalletEntry e = new BdtWalletEntry();
        e.setUserId(userId);
        e.setAmountBdt(amount.setScale(2));
        e.setReason(reason);
        e.setSourceId(sourceId);
        e.setCreatedAt(LocalDateTime.now());
        return entries.save(e);
    }
}