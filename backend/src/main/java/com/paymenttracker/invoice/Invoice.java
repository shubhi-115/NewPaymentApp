package com.paymenttracker.invoice;

import com.paymenttracker.payment.PaymentRecord;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "INVOICES")
public class Invoice {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "invoice_seq")
    @SequenceGenerator(name = "invoice_seq", sequenceName = "INVOICE_SEQ", allocationSize = 1)
    private Long id;

    @Column(name = "INVOICE_NUMBER", nullable = false, length = 120)
    private String invoiceNumber;

    @Column(name = "INVOICE_DATE", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "UTR_NUMBER", length = 120)
    private String utrNumber;

    @Column(name = "INVOICE_FILE_NAME", length = 255)
    private String invoiceFileName;

    @Column(name = "INVOICE_STORAGE_PATH", length = 500)
    private String invoiceStoragePath;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "PAYMENT_RECORD_ID", nullable = false)
    private PaymentRecord paymentRecord;

    @Column(name = "CREATED_AT", updatable = false)
    private Instant createdAt;

    @Column(name = "UPDATED_AT")
    private Instant updatedAt;

    protected Invoice() {}

    public Invoice(String invoiceNumber, LocalDate invoiceDate, String utrNumber, String invoiceFileName,
                   String invoiceStoragePath, PaymentRecord paymentRecord) {
        this.invoiceNumber = invoiceNumber;
        this.invoiceDate = invoiceDate;
        this.utrNumber = utrNumber;
        this.invoiceFileName = invoiceFileName;
        this.invoiceStoragePath = invoiceStoragePath;
        this.paymentRecord = paymentRecord;
    }

    public void update(String invoiceNumber, LocalDate invoiceDate, String utrNumber,
                       String invoiceFileName, String invoiceStoragePath) {
        this.invoiceNumber = invoiceNumber;
        this.invoiceDate = invoiceDate;
        this.utrNumber = utrNumber;
        this.invoiceFileName = invoiceFileName;
        this.invoiceStoragePath = invoiceStoragePath;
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
    public String getInvoiceNumber() { return invoiceNumber; }
    public LocalDate getInvoiceDate() { return invoiceDate; }
    public String getUtrNumber() { return utrNumber; }
    public String getInvoiceFileName() { return invoiceFileName; }
    public String getInvoiceStoragePath() { return invoiceStoragePath; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public PaymentRecord getPaymentRecord() { return paymentRecord; }
}
