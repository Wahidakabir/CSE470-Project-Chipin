package com.chipin.chipin.repository;

import com.chipin.chipin.model.BdtWalletEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface BdtWalletEntryRepository extends JpaRepository<BdtWalletEntry, Long> {
    List<BdtWalletEntry> findByUserIdOrderByIdDesc(String userId);
}