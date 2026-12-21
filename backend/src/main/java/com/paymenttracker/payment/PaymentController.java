package com.paymenttracker.payment;

import com.paymenttracker.invoice.Invoice;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.ContentDisposition;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/payments")
@Validated
public class PaymentController {
    private final PaymentService paymentService;
    private final InvoiceService invoiceService;

    public PaymentController(PaymentService paymentService, InvoiceService invoiceService) {
        this.paymentService = paymentService;
        this.invoiceService = invoiceService;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<PaymentResponse> list(Authentication authentication) {
        return paymentService.list(authentication.getName()).stream().map(PaymentResponse::from).toList();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public PaymentResponse create(
            Authentication authentication,
            @RequestParam(value = "team", required = false) String team,
            @RequestParam("submittedDate") @NotNull LocalDate submittedDate,
            @RequestParam("type") @NotNull PaymentType type,
            @RequestParam("details") @NotBlank @Size(max = 2000) String details,
            @RequestParam(value = "poNumber", required = false) @Size(max = 120) String poNumber,
            @RequestPart("paymentNote") MultipartFile paymentNote) throws IOException {
        var saved = paymentService.create(authentication.getName(), team,
                new PaymentService.CreatePaymentRequest(submittedDate, type, details, poNumber), paymentNote);
        return PaymentResponse.from(saved);
    }

    @GetMapping("/{id}/payment-note")
    public ResponseEntity<Resource> note(Authentication authentication, @PathVariable Long id) throws IOException {
        var payment = paymentService.get(authentication.getName(), id);
        Resource file = paymentService.paymentNote(authentication.getName(), id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(payment.getNoteFileName(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(file);
    }

    @GetMapping("/{id}/invoices")
    @Transactional(readOnly = true)
    public List<InvoiceResponse> invoices(Authentication authentication, @PathVariable Long id) {
        return invoiceService.list(authentication.getName(), id).stream().map(InvoiceResponse::from).toList();
    }

    @PostMapping("/{id}/invoices")
    public InvoiceResponse addInvoice(Authentication authentication, @PathVariable Long id,
                                      @Valid @RequestBody CreateInvoiceRequest request) {
        return InvoiceResponse.from(invoiceService.add(authentication.getName(), id, request));
    }

    public record PaymentResponse(Long id, LocalDate submittedDate, String noteFileName, PaymentType type,
                                 String details, String poNumber, String team, String createdBy,
                                 List<InvoiceResponse> invoices) {
        static PaymentResponse from(PaymentRecord payment) {
            return new PaymentResponse(payment.getId(), payment.getSubmittedDate(), payment.getNoteFileName(),
                    payment.getType(), payment.getDetails(), payment.getPoNumber(), payment.getTeam().name(),
                    payment.getCreatedBy(), payment.getInvoices().stream().map(InvoiceResponse::from).toList());
        }
    }

    public record CreateInvoiceRequest(
            @NotBlank @Size(max = 120) String invoiceNumber,
            @NotNull LocalDate invoiceDate,
            @Size(max = 120) String utrNumber) {}

    public record InvoiceResponse(Long id, String invoiceNumber, LocalDate invoiceDate, String utrNumber) {
        static InvoiceResponse from(Invoice invoice) {
            return new InvoiceResponse(invoice.getId(), invoice.getInvoiceNumber(),
                    invoice.getInvoiceDate(), invoice.getUtrNumber());
        }
    }
}
