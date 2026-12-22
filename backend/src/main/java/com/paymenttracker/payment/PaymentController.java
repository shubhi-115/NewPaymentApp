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
import org.springframework.http.MediaTypeFactory;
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
    private final SpreadsheetImportService spreadsheetImportService;

    public PaymentController(PaymentService paymentService, InvoiceService invoiceService,
                             SpreadsheetImportService spreadsheetImportService) {
        this.paymentService = paymentService;
        this.invoiceService = invoiceService;
        this.spreadsheetImportService = spreadsheetImportService;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<PaymentResponse> list(Authentication authentication,
                                      @RequestParam(required = false) String team) {
        return paymentService.list(authentication.getName(), team).stream().map(PaymentResponse::from).toList();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public PaymentResponse create(
            Authentication authentication,
            @RequestParam(value = "team", required = false) String team,
            @RequestParam("submittedDate") @NotNull @jakarta.validation.constraints.Past LocalDate submittedDate,
            @RequestParam("type") @NotNull PaymentType type,
            @RequestParam("details") @NotBlank @Size(max = 2000) String details,
            @RequestParam(value = "poNumber", required = false) @Size(max = 120) String poNumber,
            @RequestPart("paymentNote") MultipartFile paymentNote) throws IOException {
        var saved = paymentService.create(authentication.getName(), team,
                new PaymentService.CreatePaymentRequest(submittedDate, type, details, poNumber), paymentNote);
        return PaymentResponse.from(saved);
    }

    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public PaymentResponse update(
            Authentication authentication,
            @PathVariable Long id,
            @RequestParam(value = "team", required = false) String team,
            @RequestParam("submittedDate") @NotNull @jakarta.validation.constraints.Past LocalDate submittedDate,
            @RequestParam("type") @NotNull PaymentType type,
            @RequestParam("details") @NotBlank @Size(max = 2000) String details,
            @RequestParam(value = "poNumber", required = false) @Size(max = 120) String poNumber,
            @RequestPart(value = "paymentNote", required = false) MultipartFile paymentNote) throws IOException {
        var saved = paymentService.update(authentication.getName(), id, team,
                new PaymentService.CreatePaymentRequest(submittedDate, type, details, poNumber), paymentNote);
        return PaymentResponse.from(saved);
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SpreadsheetImportService.ImportResult importPayments(
            Authentication authentication,
            @RequestParam(value = "team", required = false) String team,
            @RequestPart("workbook") MultipartFile workbook) throws IOException {
        return spreadsheetImportService.importPayments(authentication.getName(), team, workbook);
    }

    @GetMapping("/{id}/payment-note")
    public ResponseEntity<Resource> note(Authentication authentication, @PathVariable Long id,
                                         @RequestParam(defaultValue = "false") boolean download) throws IOException {
        var payment = paymentService.get(authentication.getName(), id);
        Resource file = paymentService.paymentNote(authentication.getName(), id);
        MediaType contentType = MediaTypeFactory.getMediaType(payment.getNoteFileName())
                .orElse(MediaType.APPLICATION_OCTET_STREAM);
        ContentDisposition disposition = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(payment.getNoteFileName(), java.nio.charset.StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(contentType)
                .body(file);
    }

    @GetMapping("/{id}/invoices")
    @Transactional(readOnly = true)
    public List<InvoiceResponse> invoices(Authentication authentication, @PathVariable Long id) {
        return invoiceService.list(authentication.getName(), id).stream().map(InvoiceResponse::from).toList();
    }

    @PostMapping(value = "/{id}/invoices", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public InvoiceResponse addInvoice(Authentication authentication, @PathVariable Long id,
                                      @RequestParam("invoiceNumber") @NotBlank @Size(max = 120) String invoiceNumber,
                                      @RequestParam("invoiceDate") @NotNull LocalDate invoiceDate,
                                      @RequestParam(value = "utrNumber", required = false) @Size(max = 120) String utrNumber,
                                      @RequestPart(value = "invoiceFile", required = false) MultipartFile invoiceFile)
            throws IOException {
        return InvoiceResponse.from(invoiceService.add(authentication.getName(), id,
                new CreateInvoiceRequest(invoiceNumber, invoiceDate, utrNumber), invoiceFile));
    }

    @PutMapping(value = "/{id}/invoices/{invoiceId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public InvoiceResponse updateInvoice(Authentication authentication, @PathVariable Long id,
                                         @PathVariable Long invoiceId,
                                         @RequestParam("invoiceNumber") @NotBlank @Size(max = 120) String invoiceNumber,
                                         @RequestParam("invoiceDate") @NotNull LocalDate invoiceDate,
                                         @RequestParam(value = "utrNumber", required = false) @Size(max = 120) String utrNumber,
                                         @RequestPart(value = "invoiceFile", required = false) MultipartFile invoiceFile)
            throws IOException {
        return InvoiceResponse.from(invoiceService.update(authentication.getName(), id, invoiceId,
                new CreateInvoiceRequest(invoiceNumber, invoiceDate, utrNumber), invoiceFile));
    }

    @PostMapping(value = "/{id}/invoices/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SpreadsheetImportService.ImportResult importInvoices(Authentication authentication,
                                                                 @PathVariable Long id,
                                                                 @RequestPart("workbook") MultipartFile workbook)
            throws IOException {
        return spreadsheetImportService.importInvoices(authentication.getName(), id, workbook);
    }

    @GetMapping("/{paymentId}/invoices/{invoiceId}/file")
    public ResponseEntity<Resource> invoiceFile(Authentication authentication, @PathVariable Long paymentId,
                                                @PathVariable Long invoiceId,
                                                @RequestParam(defaultValue = "false") boolean download)
            throws IOException {
        Invoice invoice = invoiceService.get(authentication.getName(), paymentId, invoiceId);
        Resource file = invoiceService.file(authentication.getName(), paymentId, invoiceId);
        MediaType contentType = MediaTypeFactory.getMediaType(invoice.getInvoiceFileName())
                .orElse(MediaType.APPLICATION_OCTET_STREAM);
        ContentDisposition disposition = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(invoice.getInvoiceFileName(), java.nio.charset.StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(contentType).body(file);
    }

    public record PaymentResponse(Long id, LocalDate submittedDate, String noteFileName, PaymentType type,
                                 String details, String poNumber, String team, String createdBy,
                                 java.time.Instant createdAt, java.time.Instant updatedAt,
                                 List<InvoiceResponse> invoices) {
        static PaymentResponse from(PaymentRecord payment) {
            return new PaymentResponse(payment.getId(), payment.getSubmittedDate(), payment.getNoteFileName(),
                    payment.getType(), payment.getDetails(), payment.getPoNumber(), payment.getTeam().name(),
                    payment.getCreatedBy(), payment.getCreatedAt(), payment.getUpdatedAt(),
                    payment.getInvoices().stream().map(InvoiceResponse::from).toList());
        }
    }

    public record CreateInvoiceRequest(
            @NotBlank @Size(max = 120) String invoiceNumber,
            @NotNull LocalDate invoiceDate,
            @Size(max = 120) String utrNumber) {}

    public record InvoiceResponse(Long id, String invoiceNumber, LocalDate invoiceDate, String utrNumber,
                                  String invoiceFileName, java.time.Instant createdAt, java.time.Instant updatedAt) {
        static InvoiceResponse from(Invoice invoice) {
            return new InvoiceResponse(invoice.getId(), invoice.getInvoiceNumber(),
                    invoice.getInvoiceDate(), invoice.getUtrNumber(), invoice.getInvoiceFileName(),
                    invoice.getCreatedAt(), invoice.getUpdatedAt());
        }
    }
}
