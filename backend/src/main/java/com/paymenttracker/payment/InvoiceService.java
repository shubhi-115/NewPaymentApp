package com.paymenttracker.payment;

import com.paymenttracker.invoice.Invoice;
import com.paymenttracker.invoice.InvoiceRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    public Invoice add(String username, Long paymentId, PaymentController.CreateInvoiceRequest request) {
        PaymentRecord payment = payments.get(username, paymentId);
        Invoice invoice = new Invoice(request.invoiceNumber().trim(), request.invoiceDate(),
                request.utrNumber() == null || request.utrNumber().isBlank() ? null : request.utrNumber().trim(),
                payment);
        return invoices.save(invoice);
    }
}
