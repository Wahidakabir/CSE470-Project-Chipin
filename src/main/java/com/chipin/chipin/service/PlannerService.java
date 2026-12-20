package com.chipin.chipin.service;

import com.chipin.chipin.dto.PlannerComparison;
import com.chipin.chipin.dto.PlannerResult;
import com.chipin.chipin.dto.PlannerRow;
import com.chipin.chipin.model.PlannerScenario;
import com.chipin.chipin.model.PlannerScenario.Compounding;
import com.chipin.chipin.model.PlannerScenario.RateMode;
import com.chipin.chipin.model.PlannerScenario.Status;
import com.chipin.chipin.model.PlannerScenario.Type;
import com.chipin.chipin.repository.PlannerScenarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Feature 20: Loan and Savings Planner.
 * A member types in a loan, savings plan, savings goal or fixed deposit and gets the calculated schedule.
 * Only the owner can see or change a scenario. Nothing here touches any other feature.
 */
@Service
public class PlannerService {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999.99");

    private final PlannerScenarioRepository repository;

    public PlannerService(PlannerScenarioRepository repository) {
        this.repository = repository;
    }

    // ---------- Reading ----------

    @Transactional(readOnly = true)
    public List<PlannerResult> listFor(String owner) {
        List<PlannerResult> results = new ArrayList<>();
        for (PlannerScenario s : repository.findByOwnerUserIdOrderByIdDesc(requireOwner(owner))) {
            results.add(calculate(s));
        }
        return results;
    }

    @Transactional(readOnly = true)
    public PlannerResult resultFor(Long id, String owner) {
        return calculate(requireOwned(id, owner));
    }

    @Transactional(readOnly = true)
    public PlannerComparison compare(Long firstId, Long secondId, String owner) {
        if (firstId == null || secondId == null || firstId.equals(secondId)) {
            throw new IllegalArgumentException("Choose two different scenarios to compare.");
        }
        PlannerResult a = calculate(requireOwned(firstId, owner));
        PlannerResult b = calculate(requireOwned(secondId, owner));
        if (a.getScenario().getType() != b.getScenario().getType()) {
            throw new IllegalArgumentException("Only two scenarios of the same type can be compared.");
        }
        return new PlannerComparison(a, b, verdict(a, b));
    }

    // The month-by-month table as CSV text, for download.
    @Transactional(readOnly = true)
    public String csvFor(Long id, String owner) {
        PlannerResult r = calculate(requireOwned(id, owner));
        StringBuilder sb = new StringBuilder();
        sb.append("Scenario,").append(csv(r.getScenario().getName())).append('\n');
        sb.append("Type,").append(r.getTypeLabel()).append('\n');
        sb.append("Month,Payment or deposit,Interest,Principal,Balance\n");
        for (PlannerRow row : r.getRows()) {
            sb.append(row.getMonth()).append(',')
                    .append(row.getAmount().toPlainString()).append(',')
                    .append(row.getInterest().toPlainString()).append(',')
                    .append(row.getPrincipalPart().toPlainString()).append(',')
                    .append(row.getBalance().toPlainString()).append('\n');
        }
        return sb.toString();
    }

    // ---------- Writing ----------

    // Old signature, kept so existing tests keep working. Uses the default options.
    @Transactional
    public PlannerScenario create(String owner, String name, Type type, BigDecimal amount,
                                  BigDecimal annualRatePercent, int months) {
        return create(owner, name, type, amount, annualRatePercent, months,
                RateMode.REDUCING, BigDecimal.ZERO, Compounding.MONTHLY);
    }

    @Transactional
    public PlannerScenario create(String owner, String name, Type type, BigDecimal amount,
                                  BigDecimal annualRatePercent, int months,
                                  RateMode rateMode, BigDecimal extraPayment, Compounding compounding) {
        PlannerScenario s = new PlannerScenario();
        s.setOwnerUserId(requireOwner(owner));
        if (type == null) {
            throw new IllegalArgumentException("Choose a scenario type.");
        }
        s.setType(type);
        apply(s, name, amount, annualRatePercent, months, rateMode, extraPayment, compounding);
        s.setStatus(Status.ACTIVE);
        s.setCreatedAt(LocalDateTime.now());
        s.setUpdatedAt(s.getCreatedAt());
        return repository.save(s);
    }

    // Old signature, kept so existing tests keep working. Leaves the options as they were.
    @Transactional
    public PlannerScenario update(Long id, String owner, String name, BigDecimal amount,
                                  BigDecimal annualRatePercent, int months) {
        PlannerScenario s = requireOwned(id, owner);
        return update(id, owner, name, amount, annualRatePercent, months,
                s.getRateMode(), s.getExtraPayment(), s.getCompounding());
    }

    @Transactional
    public PlannerScenario update(Long id, String owner, String name, BigDecimal amount,
                                  BigDecimal annualRatePercent, int months,
                                  RateMode rateMode, BigDecimal extraPayment, Compounding compounding) {
        PlannerScenario s = requireOwned(id, owner);
        if (s.getStatus() == Status.ARCHIVED) {
            throw new IllegalStateException("Restore this scenario before editing it.");
        }
        apply(s, name, amount, annualRatePercent, months, rateMode, extraPayment, compounding);
        s.setUpdatedAt(LocalDateTime.now());
        return repository.save(s);
    }

    // Makes an active copy so a member can change one number and compare.
    @Transactional
    public PlannerScenario copy(Long id, String owner) {
        PlannerScenario src = requireOwned(id, owner);
        PlannerScenario c = new PlannerScenario();
        c.setOwnerUserId(src.getOwnerUserId());
        String name = "Copy of " + src.getName();
        c.setName(name.length() > 80 ? name.substring(0, 80) : name);
        c.setType(src.getType());
        c.setAmount(src.getAmount());
        c.setAnnualRatePercent(src.getAnnualRatePercent());
        c.setMonths(src.getMonths());
        c.setRateMode(src.getRateMode());
        c.setExtraPayment(src.getExtraPayment());
        c.setCompounding(src.getCompounding());
        c.setStatus(Status.ACTIVE);
        c.setCreatedAt(LocalDateTime.now());
        c.setUpdatedAt(c.getCreatedAt());
        return repository.save(c);
    }

    @Transactional
    public PlannerScenario archive(Long id, String owner) {
        PlannerScenario s = requireOwned(id, owner);
        if (s.getStatus() == Status.ARCHIVED) {
            throw new IllegalStateException("This scenario is already archived.");
        }
        s.setStatus(Status.ARCHIVED);
        s.setUpdatedAt(LocalDateTime.now());
        return repository.save(s);
    }

    @Transactional
    public PlannerScenario restore(Long id, String owner) {
        PlannerScenario s = requireOwned(id, owner);
        if (s.getStatus() == Status.ACTIVE) {
            throw new IllegalStateException("This scenario is not archived.");
        }
        s.setStatus(Status.ACTIVE);
        s.setUpdatedAt(LocalDateTime.now());
        return repository.save(s);
    }

    @Transactional
    public void delete(Long id, String owner) {
        repository.delete(requireOwned(id, owner));
    }

    // ---------- Calculation ----------

    private PlannerResult calculate(PlannerScenario s) {
        BigDecimal amount = s.getAmount();
        BigDecimal rate = s.getAnnualRatePercent();
        int months = s.getMonths();
        BigDecimal zero = BigDecimal.ZERO.setScale(2);

        switch (s.getType()) {
            case LOAN: {
                if (s.getRateMode() == RateMode.FLAT) {
                    List<PlannerRow> rows = PlannerCalculator.flatSchedule(amount, rate, months);
                    BigDecimal paid = PlannerCalculator.sumAmount(rows);
                    return new PlannerResult(s, PlannerCalculator.flatPayment(amount, rate, months), paid,
                            PlannerCalculator.sumInterest(rows), zero, rows, null, null,
                            PlannerCalculator.effectiveAnnualPercent(amount, paid, months));
                }
                BigDecimal payment = PlannerCalculator.loanPayment(amount, rate, months);
                if (s.getExtraPayment().signum() > 0) {
                    List<PlannerRow> rows = PlannerCalculator.loanScheduleWithExtra(
                            amount, rate, months, s.getExtraPayment());
                    List<PlannerRow> normal = PlannerCalculator.loanSchedule(amount, rate, months);
                    return new PlannerResult(s, payment, PlannerCalculator.sumAmount(rows),
                            PlannerCalculator.sumInterest(rows), zero, rows,
                            months - rows.size(),
                            PlannerCalculator.sumInterest(normal).subtract(PlannerCalculator.sumInterest(rows)),
                            null);
                }
                List<PlannerRow> rows = PlannerCalculator.loanSchedule(amount, rate, months);
                return new PlannerResult(s, payment, PlannerCalculator.sumAmount(rows),
                        PlannerCalculator.sumInterest(rows), zero, rows, null, null, null);
            }
            case SAVINGS: {
                List<PlannerRow> rows = PlannerCalculator.savingsSchedule(amount, rate, months);
                return new PlannerResult(s, amount.setScale(2, RoundingMode.HALF_UP),
                        PlannerCalculator.sumAmount(rows), PlannerCalculator.sumInterest(rows),
                        rows.get(rows.size() - 1).getBalance(), rows, null, null, null);
            }
            case GOAL: {
                BigDecimal deposit = PlannerCalculator.goalDeposit(amount, rate, months);
                List<PlannerRow> rows = PlannerCalculator.savingsSchedule(deposit, rate, months);
                return new PlannerResult(s, deposit, PlannerCalculator.sumAmount(rows),
                        PlannerCalculator.sumInterest(rows), rows.get(rows.size() - 1).getBalance(),
                        rows, null, null, null);
            }
            default: { // FIXED_DEPOSIT
                List<PlannerRow> rows = PlannerCalculator.fixedDepositSchedule(
                        amount, rate, months, s.getCompounding());
                return new PlannerResult(s, amount.setScale(2, RoundingMode.HALF_UP),
                        amount.setScale(2, RoundingMode.HALF_UP), PlannerCalculator.sumInterest(rows),
                        rows.get(rows.size() - 1).getBalance(), rows, null, null, null);
            }
        }
    }

    private String verdict(PlannerResult a, PlannerResult b) {
        String an = a.getScenario().getName();
        String bn = b.getScenario().getName();
        switch (a.getScenario().getType()) {
            case LOAN: {
                int c = a.getTotalInterest().compareTo(b.getTotalInterest());
                if (c == 0) {
                    return "Both loans cost the same interest.";
                }
                BigDecimal diff = a.getTotalInterest().subtract(b.getTotalInterest()).abs();
                return (c < 0 ? an : bn) + " costs ৳" + diff + " less in interest.";
            }
            case GOAL: {
                int c = a.getPeriodicAmount().compareTo(b.getPeriodicAmount());
                if (c == 0) {
                    return "Both goals need the same monthly deposit.";
                }
                BigDecimal diff = a.getPeriodicAmount().subtract(b.getPeriodicAmount()).abs();
                return (c < 0 ? an : bn) + " needs ৳" + diff + " less each month.";
            }
            default: {
                int c = a.getEndAmount().compareTo(b.getEndAmount());
                if (c == 0) {
                    return "Both plans end with the same amount.";
                }
                BigDecimal diff = a.getEndAmount().subtract(b.getEndAmount()).abs();
                return (c > 0 ? an : bn) + " ends with ৳" + diff + " more.";
            }
        }
    }

    // ---------- Validation ----------

    // Checks every field and copies it onto the scenario. Options that do not apply to the type are reset.
    private void apply(PlannerScenario s, String name, BigDecimal amount, BigDecimal rate, int months,
                       RateMode rateMode, BigDecimal extraPayment, Compounding compounding) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) {
            throw new IllegalArgumentException("Give the scenario a name.");
        }
        if (cleanName.length() > 80) {
            throw new IllegalArgumentException("The name cannot exceed 80 characters.");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("The amount must be greater than zero.");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException("The amount is too large.");
        }
        if (rate == null || rate.signum() < 0 || rate.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("The yearly rate must be between 0 and 100 percent.");
        }
        if (months < 1 || months > 360) {
            throw new IllegalArgumentException("The term must be between 1 and 360 months.");
        }

        RateMode mode = RateMode.REDUCING;
        BigDecimal extra = BigDecimal.ZERO.setScale(2);
        Compounding comp = Compounding.MONTHLY;

        if (s.getType() == Type.LOAN) {
            mode = rateMode == null ? RateMode.REDUCING : rateMode;
            extra = extraPayment == null ? BigDecimal.ZERO : extraPayment;
            if (extra.signum() < 0) {
                throw new IllegalArgumentException("The extra payment cannot be negative.");
            }
            if (extra.compareTo(amount) > 0) {
                throw new IllegalArgumentException("The extra payment cannot be more than the loan amount.");
            }
            if (mode == RateMode.FLAT && extra.signum() > 0) {
                throw new IllegalArgumentException("Extra payments work only with a reducing-balance loan.");
            }
            extra = extra.setScale(2, RoundingMode.HALF_UP);
        }
        if (s.getType() == Type.FIXED_DEPOSIT) {
            comp = compounding == null ? Compounding.MONTHLY : compounding;
            if (months % comp.periodMonths() != 0) {
                throw new IllegalArgumentException("With " + comp.name().toLowerCase(Locale.ROOT)
                        + " compounding the term must be a multiple of " + comp.periodMonths() + " months.");
            }
        }

        s.setName(cleanName);
        s.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
        s.setAnnualRatePercent(rate.setScale(2, RoundingMode.HALF_UP));
        s.setMonths(months);
        s.setRateMode(mode);
        s.setExtraPayment(extra);
        s.setCompounding(comp);
    }

    private PlannerScenario requireOwned(Long id, String owner) {
        String me = requireOwner(owner);
        PlannerScenario s = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Scenario not found."));
        if (!me.equals(s.getOwnerUserId())) {
            throw new SecurityException("This scenario belongs to another member.");
        }
        return s;
    }

    private String requireOwner(String owner) {
        if (owner == null || owner.isBlank()) {
            throw new IllegalArgumentException("You must be signed in.");
        }
        return owner.trim();
    }

    // Quotes a CSV value, and defuses text that a spreadsheet would run as a formula.
    private String csv(String value) {
        String t = value == null ? "" : value;
        if (!t.isEmpty() && "=+-@".indexOf(t.charAt(0)) >= 0) {
            t = "'" + t;
        }
        if (t.contains(",") || t.contains("\"") || t.contains("\n")) {
            t = "\"" + t.replace("\"", "\"\"") + "\"";
        }
        return t;
    }
}