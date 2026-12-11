package com.chipin.chipin.repository;

import com.chipin.chipin.model.ConversionRate;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversionRateRepository extends JpaRepository<ConversionRate, Long> {
}