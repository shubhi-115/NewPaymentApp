package com.paymenttracker.payment;

import com.paymenttracker.invoice.Invoice;
import com.paymenttracker.invoice.InvoiceRepository;
import java.io.IOException;
import java.util.List;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InvoiceService {
    private final PaymentService payments;
    private final InvoiceRepository invoices;

    public InvoiceService(PaymentService payments, InvoiceRepository invoices) {
        this.payments = payments;
        this.invoices = invoices;
    }

    @Transactional(readOnly = true)
    public List<Invoice> list(String username, Long paymentId) {
        return payments.get(username, paymentId).getInvoices();
    }

    @Transactional
    public Invoice add(String pfNumber, Long paymentId, PaymentController.CreateInvoiceRequest request,
                       MultipartFile invoiceFile) throws IOException {
        PaymentRecord payment = payments.get(pfNumber, paymentId);
        if (request.invoiceDate() == null || request.invoiceDate().isBefore(payment.getSubmittedDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invoice date must be on or after the payment submitted date.");
        }
        PaymentService.StoredFile storedFile = invoiceFile == null || invoiceFile.isEmpty()
                ? null : payments.storeInvoiceFile(invoiceFile);
        Invoice invoice = new Invoice(request.invoiceNumber().trim(), request.invoiceDate(),
                request.utrNumber() == null || request.utrNumber().isBlank() ? null : request.utrNumber().trim(),
                storedFile == null ? null : storedFile.originalName(),
                storedFile == null ? null : storedFile.path(), payment);
        return invoices.save(invoice);
    }

    @Transactional
    public Invoice update(String pfNumber, Long paymentId, Long invoiceId,
                          PaymentController.CreateInvoiceRequest request, MultipartFile replacementFile)
            throws IOException {
        PaymentRecord payment = payments.get(pfNumber, paymentId);
        Invoice invoice = invoices.findByIdAndPaymentRecordId(invoiceId, paymentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice not found."));
        if (request.invoiceDate() == null || request.invoiceDate().isBefore(payment.getSubmittedDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invoice date must be on or after the payment submitted date.");
        }
        PaymentService.StoredFile replacement = replacementFile == null || replacementFile.isEmpty()
                ? null : payments.storeInvoiceFile(replacementFile);
        String oldStoragePath = invoice.getInvoiceStoragePath();
        invoice.update(request.invoiceNumber().trim(), request.invoiceDate(),
                request.utrNumber() == null || request.utrNumber().isBlank() ? null : request.utrNumber().trim(),
                replacement == null ? invoice.getInvoiceFileName() : replacement.originalName(),
                replacement == null ? oldStoragePath : replacement.path());
        try {
            Invoice saved = invoices.saveAndFlush(invoice);
            if (replacement != null && StringUtils.hasText(oldStoragePath)) {
                payments.deleteAfterCommit(oldStoragePath);
            }
            return saved;
        } catch (RuntimeException exception) {
            if (replacement != null) {
                try {
                    payments.deleteStoredFile(replacement.path());
                } catch (IOException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
            }
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public Invoice get(String pfNumber, Long paymentId, Long invoiceId) {
        payments.get(pfNumber, paymentId);
        return invoices.findByIdAndPaymentRecordId(invoiceId, paymentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice not found."));
    }

    @Transactional(readOnly = true)
    public Resource file(String pfNumber, Long paymentId, Long invoiceId) throws IOException {
        Invoice invoice = get(pfNumber, paymentId, invoiceId);
        if (!StringUtils.hasText(invoice.getInvoiceStoragePath())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice file not found.");
        }
        return payments.storedFile(invoice.getInvoiceStoragePath());
    }
}
