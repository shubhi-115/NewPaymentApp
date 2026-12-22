package com.paymenttracker.payment;

import com.paymenttracker.invoice.Invoice;
import com.paymenttracker.user.Team;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "PAYMENT_RECORDS")
public class PaymentRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "payment_record_seq")
    @SequenceGenerator(name = "payment_record_seq", sequenceName = "PAYMENT_RECORD_SEQ", allocationSize = 1)
    private Long id;

    @Column(name = "SUBMITTED_DATE", nullable = false)
    private LocalDate submittedDate;

    @Column(name = "NOTE_FILE_NAME", nullable = false, length = 255)
    private String noteFileName;

    @Column(name = "NOTE_STORAGE_PATH", nullable = false, length = 500)
    private String noteStoragePath;

    @Enumerated(EnumType.STRING)
    @Column(name = "PAYMENT_TYPE", nullable = false, length = 20)
    private PaymentType type;

    @Column(name = "DETAILS", nullable = false, length = 2000)
    private String details;

    @Column(name = "PO_NUMBER", length = 120)
    private String poNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "TEAM_NAME", nullable = false, length = 10)
    private Team team;

    @Column(name = "CREATED_BY", nullable = false, length = 80)
    private String createdBy;

    @Column(name = "CREATED_AT", updatable = false)
    private Instant createdAt;

    @Column(name = "UPDATED_AT")
    private Instant updatedAt;

    @OneToMany(mappedBy = "paymentRecord", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<Invoice> invoices = new ArrayList<>();

    protected PaymentRecord() {}

    public PaymentRecord(LocalDate submittedDate, String noteFileName, String noteStoragePath,
                         PaymentType type, String details, String poNumber, Team team, String createdBy) {
        this.submittedDate = submittedDate;
        this.noteFileName = noteFileName;
        this.noteStoragePath = noteStoragePath;
        this.type = type;
        this.details = details;
        this.poNumber = poNumber;
        this.team = team;
        this.createdBy = createdBy;
    }

    public void update(LocalDate submittedDate, String noteFileName, String noteStoragePath,
                       PaymentType type, String details, String poNumber, Team team) {
        this.submittedDate = submittedDate;
        this.noteFileName = noteFileName;
        this.noteStoragePath = noteStoragePath;
        this.type = type;
        this.details = details;
        this.poNumber = poNumber;
        this.team = team;
    }

    @PrePersist
    void setCreationTimestamps() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void setUpdatedTimestamp() {
        updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public LocalDate getSubmittedDate() { return submittedDate; }
    public String getNoteFileName() { return noteFileName; }
    public String getNoteStoragePath() { return noteStoragePath; }
    public PaymentType getType() { return type; }
    public String getDetails() { return details; }
    public String getPoNumber() { return poNumber; }
    public Team getTeam() { return team; }
    public String getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<Invoice> getInvoices() { return invoices; }
}
