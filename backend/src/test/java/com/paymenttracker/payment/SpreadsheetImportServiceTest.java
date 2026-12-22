package com.paymenttracker.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.paymenttracker.invoice.InvoiceRepository;
import com.paymenttracker.user.AppUser;
import com.paymenttracker.user.Team;
import com.paymenttracker.user.UserRepository;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Optional;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class SpreadsheetImportServiceTest {
    @TempDir
    Path temporaryDirectory;

    private PaymentRepository payments;
    private InvoiceRepository invoices;
    private UserRepository users;
    private PaymentService paymentService;
    private LocalImportFileStore files;
    private SpreadsheetImportService service;
    private Path importDirectory;

    @BeforeEach
    void setUp() throws IOException {
        payments = mock(PaymentRepository.class);
        invoices = mock(InvoiceRepository.class);
        users = mock(UserRepository.class);
        paymentService = mock(PaymentService.class);
        importDirectory = temporaryDirectory.resolve("import-files");
        files = new LocalImportFileStore(importDirectory.toString(),
                temporaryDirectory.resolve("uploads").toString());
        service = new SpreadsheetImportService(payments, invoices, users, paymentService, files);
    }

    @Test
    void importsPaymentRowsAndCopiesFilesFromImportFolder() throws Exception {
        Path note = importDirectory.resolve("notes").resolve("note.pdf");
        Files.createDirectories(note.getParent());
        Files.write(note, new byte[] {1, 2, 3});
        when(users.findByPfNumber("1234567"))
                .thenReturn(Optional.of(new AppUser("1234567", "hash", Team.MBS, "USER")));

        var result = service.importPayments("1234567", null, paymentWorkbook("notes/note.pdf"));

        assertThat(result.importedCount()).isEqualTo(1);
        verify(payments).saveAllAndFlush(anyList());
        assertThat(countUploadedFiles()).isEqualTo(1);
    }

    @Test
    void rejectsPathsOutsideImportFolderWithoutSavingRows() throws Exception {
        when(users.findByPfNumber("1234567"))
                .thenReturn(Optional.of(new AppUser("1234567", "hash", Team.MBS, "USER")));

        assertThatThrownBy(() -> service.importPayments("1234567", null, paymentWorkbook("../private.pdf")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Nothing was imported");

        verifyNoInteractions(payments);
    }

    @Test
    void importsInvoiceRowsForTheSelectedPayment() throws Exception {
        Path invoiceFile = importDirectory.resolve("invoice.pdf");
        Files.createDirectories(importDirectory);
        Files.write(invoiceFile, new byte[] {1, 2, 3});
        var payment = new PaymentRecord(LocalDate.parse("2025-12-01"), "note.pdf",
                temporaryDirectory.resolve("note.pdf").toString(), PaymentType.REVENUE,
                "Payment", "PO-1", Team.MBS, "1234567");
        when(paymentService.get("1234567", 9L)).thenReturn(payment);

        var result = service.importInvoices("1234567", 9L, invoiceWorkbook("invoice.pdf"));

        assertThat(result.importedCount()).isEqualTo(1);
        verify(invoices).saveAllAndFlush(anyList());
        assertThat(countUploadedFiles()).isEqualTo(1);
    }

    private MockMultipartFile paymentWorkbook(String filePath) throws IOException {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Payments");
            var headers = sheet.createRow(0);
            headers.createCell(0).setCellValue("date_submitted");
            headers.createCell(1).setCellValue("Type");
            headers.createCell(2).setCellValue("Details");
            headers.createCell(3).setCellValue("po_number");
            headers.createCell(4).setCellValue("payment_note_file");
            var row = sheet.createRow(1);
            row.createCell(0).setCellValue("2025-12-01");
            row.createCell(1).setCellValue("Revenue");
            row.createCell(2).setCellValue("Example");
            row.createCell(3).setCellValue("PO-1");
            row.createCell(4).setCellValue(filePath);
            workbook.write(output);
            return xlsx("payments.xlsx", output.toByteArray());
        }
    }

    private MockMultipartFile invoiceWorkbook(String filePath) throws IOException {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Invoices");
            var headers = sheet.createRow(0);
            headers.createCell(0).setCellValue("invoice_no");
            headers.createCell(1).setCellValue("invoice_date");
            headers.createCell(2).setCellValue("UTR_no");
            headers.createCell(3).setCellValue("invoice_file");
            var row = sheet.createRow(1);
            row.createCell(0).setCellValue("INV-1");
            row.createCell(1).setCellValue("2025-12-01");
            row.createCell(2).setCellValue("UTR-1");
            row.createCell(3).setCellValue(filePath);
            workbook.write(output);
            return xlsx("invoices.xlsx", output.toByteArray());
        }
    }

    private MockMultipartFile xlsx(String filename, byte[] content) {
        return new MockMultipartFile("workbook", filename,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", content);
    }

    private long countUploadedFiles() throws IOException {
        try (var files = Files.list(temporaryDirectory.resolve("uploads"))) {
            return files.count();
        }
    }
}
