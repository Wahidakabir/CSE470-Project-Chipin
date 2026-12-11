package com.chipin.chipin.repository;

import com.chipin.chipin.model.Conversion;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ConversionRepository extends JpaRepository<Conversion, Long> {
    List<Conversion> findByUserIdOrderByIdDesc(String userId);
    Optional<Conversion> findByQuoteId(Long quoteId);
}