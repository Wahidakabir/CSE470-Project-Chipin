package com.chipin.chipin.repository;

import com.chipin.chipin.model.ConversionCap;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface ConversionCapRepository extends JpaRepository<ConversionCap, Long> {
    Optional<ConversionCap> findByTier(String tier);
}