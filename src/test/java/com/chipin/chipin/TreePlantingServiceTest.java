package com.chipin.chipin;

import com.chipin.chipin.model.CreditTransaction;
import com.chipin.chipin.repository.CreditTransactionRepository;
import com.chipin.chipin.repository.PlantedTreeRepository;
import com.chipin.chipin.repository.PlantingBatchRepository;
import com.chipin.chipin.repository.TreePlantingSettingRepository;
import com.chipin.chipin.service.GreenCreditService;
import com.chipin.chipin.service.TreePlantingService;
import com.chipin.chipin.service.TreePlantingSettings;
import com.chipin.chipin.support.InMemoryRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class TreePlantingServiceTest {

    private final GreenCreditService credits =
            new GreenCreditService(InMemoryRepository.create(CreditTransactionRepository.class));
    private final TreePlantingSettings settings =
            new TreePlantingSettings(InMemoryRepository.create(TreePlantingSettingRepository.class));
    private final TreePlantingService service = new TreePlantingService(
            InMemoryRepository.create(PlantedTreeRepository.class),
            InMemoryRepository.create(PlantingBatchRepository.class),
            credits, settings, null);

    private void earn(String user, String amount) {
        credits.award(user, new BigDecimal(amount), "QUIZ_CORRECT");
    }

    @Test
    void plantingSpendsExactlyTheCostAndCreatesTrees() {
        earn("Afifa", "100");
        var batch = service.plant("group_01", "Afifa", 3);

        assertEquals(30, batch.getCreditsSpent());          // 3 trees at the default 10 credits each
        assertEquals(new BigDecimal("70.00"), credits.balanceOf("Afifa"));
        assertEquals(3, service.treesThisWeek("Afifa", batch.getWeekStart()));
    }

    @Test
    void insufficientCreditsAreRejectedAndNothingIsPlanted() {
        earn("Sayma", "5");

        assertThrows(IllegalStateException.class, () -> service.plant("group_01", "Sayma", 1));
        assertEquals(0, service.treesEver("Sayma"));
        assertEquals(new BigDecimal("5.00"), credits.balanceOf("Sayma"));
    }

    @Test
    void weeklyCapIsEnforced() {
        earn("Musarrat", "1000");
        service.plant("group_01", "Musarrat", 20);  // default cap is 20 trees a week

        assertThrows(IllegalStateException.class, () -> service.plant("group_01", "Musarrat", 1));
        assertEquals(20, service.treesEver("Musarrat"));
    }

    @Test
    void zeroAndNegativeCountsAreRejected() {
        earn("Mufliha", "100");

        assertThrows(IllegalArgumentException.class, () -> service.plant("group_01", "Mufliha", 0));
        assertThrows(IllegalArgumentException.class, () -> service.plant("group_01", "Mufliha", -2));
        assertEquals(new BigDecimal("100.00"), credits.balanceOf("Mufliha"));
    }

    @Test
    void changingTheCostLaterDoesNotChangeTreesAlreadyPlanted() {
        earn("Afifa", "100");
        var first = service.plant("group_01", "Afifa", 1);
        int costBefore = first.getCreditsSpent();

        settings.change(TreePlantingSettings.CREDITS_PER_TREE, 50);

        assertEquals(10, costBefore);
        assertEquals(10, service.plantingsOf("Afifa").get(0).getCreditsSpent());
    }
}