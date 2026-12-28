package de.demo.repairs;

import jakarta.persistence.*;
import java.math.BigDecimal;

/** A repair order. It can only move forward: REPORTED, QUOTED, APPROVED, DONE. */
@Entity
@Table(name = "repairs")
public class Repair {

    /** Above this amount (EUR) the property manager may not decide alone. */
    static final BigDecimal OWNER_LIMIT = new BigDecimal("1000.00");

    public enum Status { REPORTED, QUOTED, APPROVED, DONE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Two people changing the same order at once: the second one gets a conflict. */
    @Version
    private long version;

    @Column(nullable = false)
    private String unit;
    @Column(nullable = false, length = 500)
    private String description;
    @Column(nullable = false)
    private String reportedBy;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.REPORTED;
    private String contractor;
    @Column(precision = 10, scale = 2)
    private BigDecimal amount;
    private String approvedBy;

    protected Repair() {}

    Repair(String unit, String description, String reportedBy) {
        this.unit = unit;
        this.description = description;
        this.reportedBy = reportedBy;
    }

    void quote(String contractor, BigDecimal amount) {
        moveTo(Status.QUOTED, Status.REPORTED);
        this.contractor = contractor;
        this.amount = amount;
    }

    void approve(String user, boolean isOwner) {
        if (status == Status.QUOTED && !isOwner && amount.compareTo(OWNER_LIMIT) > 0) {
            throw new OwnerApprovalRequired();
        }
        moveTo(Status.APPROVED, Status.QUOTED);
        this.approvedBy = user;
    }

    void complete() {
        moveTo(Status.DONE, Status.APPROVED);
    }

    private void moveTo(Status next, Status required) {
        if (status != required) {
            throw new WrongStatus("order is " + status + ", must be " + required);
        }
        status = next;
    }

    public Long getId() { return id; }
    public String getUnit() { return unit; }
    public String getDescription() { return description; }
    public String getReportedBy() { return reportedBy; }
    public Status getStatus() { return status; }
    public String getContractor() { return contractor; }
    public BigDecimal getAmount() { return amount; }
    public String getApprovedBy() { return approvedBy; }

    static class WrongStatus extends RuntimeException {
        WrongStatus(String message) { super(message); }
    }

    static class OwnerApprovalRequired extends RuntimeException {
        OwnerApprovalRequired() { super("orders above " + OWNER_LIMIT + " EUR need the owner's approval"); }
    }
}
