package com.chipin.chipin;

import com.chipin.chipin.exception.ActiveClaimConflictException;
import com.chipin.chipin.model.Expense;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.model.VerificationStatus;
import com.chipin.chipin.repository.ExpenseRepository;
import com.chipin.chipin.repository.PaymentVerificationRepository;
import com.chipin.chipin.service.PaymentVerificationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
class PaymentVerificationIntegrationTest {

    @Autowired
    private PaymentVerificationService paymentVerificationService;

    @Autowired
    private ExpenseRepository expenseRepository;

    @MockitoSpyBean
    private PaymentVerificationRepository verificationRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private static final String GROUP = "group_01";
    private static final byte[] VALID_PNG = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x00};

    private final Set<Long> workerThreadIds = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean barrierActive = new AtomicBoolean(false);
    private CyclicBarrier flushBarrier;

    @BeforeEach
    void setUp() {
        workerThreadIds.clear();
        barrierActive.set(false);
        flushBarrier = new CyclicBarrier(2);

        // Delete previous verifications and ensure an approved expense exists so Afifa owes Mufliha ৳500
        transactionTemplate.execute(status -> {
            verificationRepository.deleteAll();
            boolean hasExpense = expenseRepository.findByGroupId(GROUP).stream()
                    .anyMatch(e -> "APPROVED".equals(e.getStatus()) && "Mufliha".equals(e.getPaidByUserId()));
            if (!hasExpense) {
                Expense e = new Expense();
                e.setGroupId(GROUP);
                e.setPaidByUserId("Mufliha");
                e.setTitle("Team Dinner");
                e.setCategory("Food");
                e.setTotalAmount(1000.0);
                Map<String, Double> splits = new LinkedHashMap<>();
                splits.put("Mufliha", 500.0);
                splits.put("Afifa", 500.0);
                e.setSplits(splits);
                e.setStatus("APPROVED");
                e.setCreatedAt(LocalDateTime.now());
                expenseRepository.save(e);
            }
            return null;
        });

        Answer<?> defaultAnswer = Mockito.mockingDetails(verificationRepository).getMockCreationSettings().getDefaultAnswer();

        // Intercept saveAndFlush strictly for registered worker threads
        doAnswer(invocation -> {
            if (barrierActive.get() && workerThreadIds.contains(Thread.currentThread().threadId())) {
                flushBarrier.await(5, TimeUnit.SECONDS);
            }
            return defaultAnswer.answer(invocation);
        }).when(verificationRepository).saveAndFlush(any());
    }

    @AfterEach
    void tearDown() {
        barrierActive.set(false);
        workerThreadIds.clear();
        if (flushBarrier != null) {
            flushBarrier.reset();
        }
    }

    private static <T extends Throwable> Optional<T> findCause(Throwable throwable, Class<T> targetType) {
        Throwable current = throwable;
        while (current != null) {
            if (targetType.isInstance(current)) {
                return Optional.of(targetType.cast(current));
            }
            current = current.getCause();
        }
        return Optional.empty();
    }

    @Test
    void concurrentDuplicateClaims_postgreSqlRace_onlyOneAcquiresKey() throws Exception {
        barrierActive.set(true);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch doneLatch = new CountDownLatch(2);

        AtomicReference<Throwable> thread1Error = new AtomicReference<>();
        AtomicReference<Throwable> thread2Error = new AtomicReference<>();

        try {
            executor.submit(() -> {
                workerThreadIds.add(Thread.currentThread().threadId());
                try {
                    transactionTemplate.execute(status -> {
                        try {
                            MockMultipartFile file = new MockMultipartFile("file", "evidence1.png", "image/png", VALID_PNG);
                            paymentVerificationService.createVerificationRequest(
                                    GROUP, "Afifa", "Mufliha", new BigDecimal("150.00"),
                                    LocalDate.now(), "bKash", "TRX-101", "Worker 1", file
                            );
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                        return null;
                    });
                } catch (Throwable t) {
                    thread1Error.set(t);
                } finally {
                    doneLatch.countDown();
                }
            });

            executor.submit(() -> {
                workerThreadIds.add(Thread.currentThread().threadId());
                try {
                    transactionTemplate.execute(status -> {
                        try {
                            MockMultipartFile file = new MockMultipartFile("file", "evidence2.png", "image/png", VALID_PNG);
                            paymentVerificationService.createVerificationRequest(
                                    GROUP, "Afifa", "Mufliha", new BigDecimal("150.00"),
                                    LocalDate.now(), "Nagad", "TRX-102", "Worker 2", file
                            );
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                        return null;
                    });
                } catch (Throwable t) {
                    thread2Error.set(t);
                } finally {
                    doneLatch.countDown();
                }
            });

            boolean finished = doneLatch.await(10, TimeUnit.SECONDS);
            assertTrue(finished, "Workers timed out and failed to complete within 10 seconds");
        } finally {
            executor.shutdown();
            try {
                if (!executor.awaitTermination(3, TimeUnit.SECONDS)) {
                    executor.shutdownNow();
                }
            } catch (InterruptedException ie) {
                executor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }

        boolean t1Success = (thread1Error.get() == null);
        boolean t2Success = (thread2Error.get() == null);

        // Exactly one thread succeeds and one fails under PostgreSQL concurrency
        assertTrue(t1Success ^ t2Success, "Exactly one thread must succeed and one must fail with conflict");

        Throwable error = t1Success ? thread2Error.get() : thread1Error.get();
        Optional<ActiveClaimConflictException> conflict = findCause(error, ActiveClaimConflictException.class);
        assertTrue(conflict.isPresent(), "The losing transaction must throw ActiveClaimConflictException");

        // Independent query outside both transactions
        List<PaymentVerification> activeClaims = verificationRepository.findByGroupIdAndStatusIn(
                GROUP, List.of(VerificationStatus.PENDING, VerificationStatus.DISPUTED));

        long countForPair = activeClaims.stream()
                .filter(c -> "Afifa".equals(c.getFromUserId()) && "Mufliha".equals(c.getToUserId()))
                .count();

        assertEquals(1L, countForPair, "Database must contain exactly ONE active claim for Afifa -> Mufliha");
    }

    @Test
    void concurrentNewClaimVsDispute_postgreSqlRace_exactlyOneWinsActiveKey() throws Exception {
        // Pre-condition: Create seed claim and mark it REJECTED (key cleared to null)
        Long rejectedClaimId = transactionTemplate.execute(status -> {
            PaymentVerification pv = new PaymentVerification();
            pv.setGroupId(GROUP);
            pv.setFromUserId("Afifa");
            pv.setToUserId("Mufliha");
            pv.setAmount(new BigDecimal("120.00"));
            pv.setPaymentDate(LocalDate.now());
            pv.setPaymentMethod("bKash");
            pv.setOriginalFileName("old.png");
            pv.setStoredFileName("old.png");
            pv.setFileType("IMAGE");
            pv.setStatus(VerificationStatus.REJECTED);
            pv.setActiveClaimKey(null);
            pv.setCreatedAt(LocalDateTime.now());
            return verificationRepository.saveAndFlush(pv).getId();
        });

        barrierActive.set(true);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch doneLatch = new CountDownLatch(2);

        AtomicReference<Throwable> newClaimError = new AtomicReference<>();
        AtomicReference<Throwable> disputeError = new AtomicReference<>();

        try {
            // Thread A: New claim
            executor.submit(() -> {
                workerThreadIds.add(Thread.currentThread().threadId());
                try {
                    transactionTemplate.execute(status -> {
                        try {
                            MockMultipartFile file = new MockMultipartFile("file", "fresh.png", "image/png", VALID_PNG);
                            paymentVerificationService.createVerificationRequest(
                                    GROUP, "Afifa", "Mufliha", new BigDecimal("180.00"),
                                    LocalDate.now(), "bKash", "TRX-NEW", "New Claim", file
                            );
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                        return null;
                    });
                } catch (Throwable t) {
                    newClaimError.set(t);
                } finally {
                    doneLatch.countDown();
                }
            });

            // Thread B: Dispute rejected claim
            executor.submit(() -> {
                workerThreadIds.add(Thread.currentThread().threadId());
                try {
                    transactionTemplate.execute(status -> {
                        paymentVerificationService.disputeRejection(rejectedClaimId, "Afifa", "Disputing older rejection");
                        return null;
                    });
                } catch (Throwable t) {
                    disputeError.set(t);
                } finally {
                    doneLatch.countDown();
                }
            });

            boolean finished = doneLatch.await(10, TimeUnit.SECONDS);
            assertTrue(finished, "Workers timed out in dispute vs new claim race");
        } finally {
            executor.shutdown();
            try {
                if (!executor.awaitTermination(3, TimeUnit.SECONDS)) {
                    executor.shutdownNow();
                }
            } catch (InterruptedException ie) {
                executor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }

        boolean newClaimSuccess = (newClaimError.get() == null);
        boolean disputeSuccess = (disputeError.get() == null);

        assertTrue(newClaimSuccess ^ disputeSuccess, "Exactly one thread must win the active claim key");

        Throwable error = newClaimSuccess ? disputeError.get() : newClaimError.get();
        Optional<ActiveClaimConflictException> conflict = findCause(error, ActiveClaimConflictException.class);
        assertTrue(conflict.isPresent(), "Losing thread must throw ActiveClaimConflictException");

        // Query outside both transactions: exactly one holds activeClaimKey
        long activeKeysCount = verificationRepository.findAll().stream()
                .filter(v -> "group_01:afifa:mufliha".equals(v.getActiveClaimKey()))
                .count();

        assertEquals(1L, activeKeysCount, "Exactly ONE record may hold the activeClaimKey in PostgreSQL");
    }

    @Test
    void unrelatedConstraintViolation_databaseCheckConstraint_rethrowsRawDataIntegrityViolation() {
        PaymentVerification invalid = new PaymentVerification();
        invalid.setGroupId(GROUP);
        invalid.setFromUserId("Afifa");
        invalid.setToUserId("Mufliha");
        invalid.setPaymentDate(LocalDate.now());
        invalid.setPaymentMethod("bKash");
        invalid.setOriginalFileName("test.jpg");
        invalid.setStoredFileName("test.jpg");
        invalid.setFileType("IMAGE");
        invalid.setStatus(VerificationStatus.PENDING);
        invalid.setCreatedAt(LocalDateTime.now());
        invalid.setActiveClaimKey("group_01:Afifa:Mufliha:negCheck");
        invalid.setAmount(new BigDecimal("-50.00")); // Violates database check constraint: amount > 0

        DataIntegrityViolationException ex = assertThrows(DataIntegrityViolationException.class, () -> {
            transactionTemplate.execute(status -> verificationRepository.saveAndFlush(invalid));
        });

        // Unrelated constraint violation must NOT be translated into ActiveClaimConflictException
        Optional<ActiveClaimConflictException> conflict = findCause(ex, ActiveClaimConflictException.class);
        assertTrue(conflict.isEmpty(), "Database CHECK constraint violations must NOT be translated into ActiveClaimConflictException");
    }
}
