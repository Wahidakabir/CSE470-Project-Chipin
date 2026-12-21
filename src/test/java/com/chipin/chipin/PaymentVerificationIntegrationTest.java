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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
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

    private static final byte[] PNG_HEADER = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    private String testGroup;
    private String testDebtor;
    private String testCreditor;
    private String expectedActiveKey;

    private final Set<Long> workerThreadIds = ConcurrentHashMap.newKeySet();
    private final Set<Long> arrivedThreadIds = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean barrierActive = new AtomicBoolean(false);
    private CyclicBarrier flushBarrier;

    @BeforeEach
    void setUp() {
        String runToken = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        // Isolated per-test group and user pair so live chipin_savings data, settlements,
        // or anomaly flags on real users never interfere with or get deleted by this test.
        testGroup = "pv_it_" + runToken;
        testDebtor = "ItDebtor_" + runToken;
        testCreditor = "ItCreditor_" + runToken;
        expectedActiveKey = PaymentVerificationService.buildCanonicalActiveClaimKey(
                testGroup, testDebtor, testCreditor);

        workerThreadIds.clear();
        arrivedThreadIds.clear();
        barrierActive.set(false);
        flushBarrier = new CyclicBarrier(2);

        // Seed a deterministic approved expense in the isolated group so testDebtor owes testCreditor ৳500.00.
        transactionTemplate.execute(status -> {
            Expense e = new Expense();
            e.setGroupId(testGroup);
            e.setPaidByUserId(testCreditor);
            e.setTitle("Integration Test Dinner " + runToken);
            e.setCategory("Food");
            e.setTotalAmount(1000.0);
            Map<String, Double> splits = new LinkedHashMap<>();
            splits.put(testCreditor, 500.0);
            splits.put(testDebtor, 500.0);
            e.setSplits(splits);
            e.setStatus("APPROVED");
            e.setCreatedAt(LocalDateTime.now().minusMinutes(1));
            expenseRepository.saveAndFlush(e);
            return null;
        });

        Answer<?> defaultAnswer = Mockito.mockingDetails(verificationRepository).getMockCreationSettings().getDefaultAnswer();

        // Intercept saveAndFlush strictly for registered worker threads.
        doAnswer(invocation -> {
            long tid = Thread.currentThread().threadId();
            if (barrierActive.get() && workerThreadIds.contains(tid)) {
                arrivedThreadIds.add(tid);
                flushBarrier.await(5, TimeUnit.SECONDS);
            }
            return defaultAnswer.answer(invocation);
        }).when(verificationRepository).saveAndFlush(any());
    }

    @AfterEach
    void tearDown() {
        barrierActive.set(false);
        workerThreadIds.clear();
        arrivedThreadIds.clear();
        if (flushBarrier != null) {
            flushBarrier.reset();
        }
        // Clean up only the records and evidence files created for this isolated testGroup.
        if (testGroup != null) {
            List<String> storedFiles = new ArrayList<>();
            transactionTemplate.execute(status -> {
                List<PaymentVerification> created = verificationRepository.findByGroupIdOrderByCreatedAtDesc(testGroup);
                for (PaymentVerification pv : created) {
                    if (pv.getStoredFileName() != null && !pv.getStoredFileName().isBlank()) {
                        storedFiles.add(pv.getStoredFileName());
                    }
                }
                if (!created.isEmpty()) {
                    verificationRepository.deleteAll(created);
                }
                List<Expense> testExpenses = expenseRepository.findByGroupId(testGroup);
                if (!testExpenses.isEmpty()) {
                    expenseRepository.deleteAll(testExpenses);
                }
                return null;
            });
            Path uploadDir = Paths.get("uploads", "payment_evidence").normalize();
            for (String stored : storedFiles) {
                Path p = uploadDir.resolve(stored).normalize();
                if (p.startsWith(uploadDir)) {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {
                    }
                }
            }
        }
    }

    private static MockMultipartFile uniquePng(String name) {
        byte[] unique = UUID.randomUUID().toString().getBytes();
        byte[] content = new byte[PNG_HEADER.length + unique.length];
        System.arraycopy(PNG_HEADER, 0, content, 0, PNG_HEADER.length);
        System.arraycopy(unique, 0, content, PNG_HEADER.length, unique.length);
        return new MockMultipartFile("file", name, "image/png", content);
    }

    private static String describeError(Throwable throwable) {
        if (throwable == null) {
            return "SUCCESS";
        }
        StringBuilder sb = new StringBuilder();
        Throwable current = throwable;
        while (current != null) {
            if (!sb.isEmpty()) {
                sb.append(" -> ");
            }
            sb.append(current.getClass().getName()).append(": ").append(current.getMessage());
            current = current.getCause();
        }
        return sb.toString();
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
                long tid = Thread.currentThread().threadId();
                workerThreadIds.add(tid);
                try {
                    transactionTemplate.execute(status -> {
                        try {
                            paymentVerificationService.createVerificationRequest(
                                    testGroup, testDebtor, testCreditor, new BigDecimal("150.00"),
                                    LocalDate.now(), "bKash", "TRX-101", "Worker 1", uniquePng("evidence1.png")
                            );
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                        return null;
                    });
                } catch (Throwable t) {
                    thread1Error.set(t);
                    if (!arrivedThreadIds.contains(tid)) {
                        flushBarrier.reset();
                    }
                } finally {
                    doneLatch.countDown();
                }
            });

            executor.submit(() -> {
                long tid = Thread.currentThread().threadId();
                workerThreadIds.add(tid);
                try {
                    transactionTemplate.execute(status -> {
                        try {
                            paymentVerificationService.createVerificationRequest(
                                    testGroup, testDebtor, testCreditor, new BigDecimal("150.00"),
                                    LocalDate.now(), "Nagad", "TRX-102", "Worker 2", uniquePng("evidence2.png")
                            );
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                        return null;
                    });
                } catch (Throwable t) {
                    thread2Error.set(t);
                    if (!arrivedThreadIds.contains(tid)) {
                        flushBarrier.reset();
                    }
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
        assertTrue(t1Success ^ t2Success,
                "Exactly one thread must succeed and one must fail with conflict. "
                        + "barrierArrivals=" + arrivedThreadIds.size() + ", "
                        + "thread1=[" + describeError(thread1Error.get()) + "], "
                        + "thread2=[" + describeError(thread2Error.get()) + "]");

        Throwable error = t1Success ? thread2Error.get() : thread1Error.get();
        Optional<ActiveClaimConflictException> conflict = findCause(error, ActiveClaimConflictException.class);
        assertTrue(conflict.isPresent(),
                "The losing transaction must throw ActiveClaimConflictException, got: " + describeError(error));

        // Independent query outside both transactions
        List<PaymentVerification> activeClaims = verificationRepository.findByGroupIdAndStatusIn(
                testGroup, List.of(VerificationStatus.PENDING, VerificationStatus.DISPUTED));

        long countForPair = activeClaims.stream()
                .filter(c -> testDebtor.equals(c.getFromUserId()) && testCreditor.equals(c.getToUserId()))
                .count();

        assertEquals(1L, countForPair, "Database must contain exactly ONE active claim for the test pair");
    }

    @Test
    void concurrentNewClaimVsDispute_postgreSqlRace_exactlyOneWinsActiveKey() throws Exception {
        // Pre-condition: Create seed claim and mark it REJECTED (key cleared to null)
        Long rejectedClaimId = transactionTemplate.execute(status -> {
            PaymentVerification pv = new PaymentVerification();
            pv.setGroupId(testGroup);
            pv.setFromUserId(testDebtor);
            pv.setToUserId(testCreditor);
            pv.setAmount(new BigDecimal("120.00"));
            pv.setPaymentDate(LocalDate.now());
            pv.setPaymentMethod("bKash");
            pv.setOriginalFileName("old-" + testGroup + ".png");
            pv.setStoredFileName("old-" + testGroup + ".png");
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
                long tid = Thread.currentThread().threadId();
                workerThreadIds.add(tid);
                try {
                    transactionTemplate.execute(status -> {
                        try {
                            paymentVerificationService.createVerificationRequest(
                                    testGroup, testDebtor, testCreditor, new BigDecimal("180.00"),
                                    LocalDate.now(), "bKash", "TRX-NEW", "New Claim", uniquePng("fresh.png")
                            );
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                        return null;
                    });
                } catch (Throwable t) {
                    newClaimError.set(t);
                    if (!arrivedThreadIds.contains(tid)) {
                        flushBarrier.reset();
                    }
                } finally {
                    doneLatch.countDown();
                }
            });

            // Thread B: Dispute rejected claim
            executor.submit(() -> {
                long tid = Thread.currentThread().threadId();
                workerThreadIds.add(tid);
                try {
                    transactionTemplate.execute(status -> {
                        paymentVerificationService.disputeRejection(rejectedClaimId, testDebtor, "Disputing older rejection");
                        return null;
                    });
                } catch (Throwable t) {
                    disputeError.set(t);
                    if (!arrivedThreadIds.contains(tid)) {
                        flushBarrier.reset();
                    }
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

        assertTrue(newClaimSuccess ^ disputeSuccess,
                "Exactly one thread must win the active claim key. "
                        + "barrierArrivals=" + arrivedThreadIds.size() + ", "
                        + "newClaim=[" + describeError(newClaimError.get()) + "], "
                        + "dispute=[" + describeError(disputeError.get()) + "]");

        Throwable error = newClaimSuccess ? disputeError.get() : newClaimError.get();
        Optional<ActiveClaimConflictException> conflict = findCause(error, ActiveClaimConflictException.class);
        assertTrue(conflict.isPresent(),
                "Losing thread must throw ActiveClaimConflictException, got: " + describeError(error));

        // Query outside both transactions: exactly one holds activeClaimKey
        long activeKeysCount = verificationRepository.findByGroupIdOrderByCreatedAtDesc(testGroup).stream()
                .filter(v -> expectedActiveKey.equals(v.getActiveClaimKey()))
                .count();

        assertEquals(1L, activeKeysCount, "Exactly ONE record may hold the activeClaimKey in PostgreSQL");
    }

    @Test
    void unrelatedConstraintViolation_databaseCheckConstraint_rethrowsRawDataIntegrityViolation() {
        PaymentVerification invalid = new PaymentVerification();
        invalid.setGroupId(testGroup);
        invalid.setFromUserId(testDebtor);
        invalid.setToUserId(testCreditor);
        invalid.setPaymentDate(LocalDate.now());
        invalid.setPaymentMethod("bKash");
        invalid.setOriginalFileName("test.jpg");
        invalid.setStoredFileName("test.jpg");
        invalid.setFileType("IMAGE");
        invalid.setStatus(VerificationStatus.PENDING);
        invalid.setCreatedAt(LocalDateTime.now());
        invalid.setActiveClaimKey(expectedActiveKey + ":negCheck");
        invalid.setAmount(new BigDecimal("-50.00")); // Violates database check constraint: amount > 0

        DataIntegrityViolationException ex = assertThrows(DataIntegrityViolationException.class, () -> {
            transactionTemplate.execute(status -> verificationRepository.saveAndFlush(invalid));
        });

        // Unrelated constraint violation must NOT be translated into ActiveClaimConflictException
        Optional<ActiveClaimConflictException> conflict = findCause(ex, ActiveClaimConflictException.class);
        assertTrue(conflict.isEmpty(), "Database CHECK constraint violations must NOT be translated into ActiveClaimConflictException");
    }
}
