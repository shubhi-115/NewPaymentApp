package com.paymenttracker.payment;

import com.paymenttracker.invoice.Invoice;
import com.paymenttracker.invoice.InvoiceRepository;
import com.paymenttracker.user.AppUser;
import com.paymenttracker.user.Team;
import com.paymenttracker.user.UserRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SpreadsheetImportService {
    private static final int MAX_ROWS = 5000;
    private static final long MAX_WORKBOOK_SIZE = 15L * 1024 * 1024;
    private static final long MAX_TOTAL_ATTACHMENT_SIZE = 512L * 1024 * 1024;
    private static final Set<String> PAYMENT_NOTE_EXTENSIONS = Set.of(".pdf");
    private static final Set<String> INVOICE_EXTENSIONS = Set.of(".pdf", ".png", ".jpg", ".jpeg");

    private final PaymentRepository payments;
    private final InvoiceRepository invoices;
    private final UserRepository users;
    private final PaymentService paymentService;
    private final LocalImportFileStore files;

    public SpreadsheetImportService(PaymentRepository payments, InvoiceRepository invoices,
                                    UserRepository users, PaymentService paymentService,
                                    LocalImportFileStore files) {
        this.payments = payments;
        this.invoices = invoices;
        this.users = users;
        this.paymentService = paymentService;
        this.files = files;
    }

    @Transactional
    public ImportResult importPayments(String pfNumber, String requestedTeam, MultipartFile workbook)
            throws IOException {
        AppUser user = users.findByPfNumber(pfNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User account not found."));
        Team team = teamForImport(user, requestedTeam);
        List<PaymentRow> rows = readPaymentRows(workbook);

        List<PathRow<PaymentRow>> resolved = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        long totalAttachmentSize = 0;
        for (PaymentRow row : rows) {
            try {
                if (!row.submittedDate().isBefore(LocalDate.now())) {
                    throw new IllegalArgumentException("Date submitted must be before today.");
                }
                requireExtension(row.filePath(), PAYMENT_NOTE_EXTENSIONS, "Payment note");
                java.nio.file.Path source = files.resolve(row.filePath());
                totalAttachmentSize = checkedTotalSize(totalAttachmentSize, source);
                resolved.add(new PathRow<>(row, source));
            } catch (IOException | IllegalArgumentException | ResponseStatusException exception) {
                errors.add("Row " + row.rowNumber() + ": " + exception.getMessage());
            }
        }
        rejectRowsWithErrors(errors);

        List<String> storedPaths = new ArrayList<>();
        try {
            List<PaymentRecord> records = new ArrayList<>();
            for (PathRow<PaymentRow> entry : resolved) {
                LocalImportFileStore.StoredFile stored = files.copyIntoUploads(entry.file());
                storedPaths.add(stored.path());
                PaymentRow row = entry.row();
                records.add(new PaymentRecord(row.submittedDate(), stored.originalName(), stored.path(),
                        row.type(), row.details(), row.poNumber(), team, user.getPfNumber()));
            }
            payments.saveAllAndFlush(records);
            return new ImportResult(records.size());
        } catch (IOException | RuntimeException exception) {
            deleteStoredFiles(storedPaths, exception);
            throw exception;
        }
    }

    @Transactional
    public ImportResult importInvoices(String pfNumber, Long paymentId, MultipartFile workbook)
            throws IOException {
        PaymentRecord payment = paymentService.get(pfNumber, paymentId);
        List<InvoiceRow> rows = readInvoiceRows(workbook);

        List<PathRow<InvoiceRow>> resolved = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        long totalAttachmentSize = 0;
        for (InvoiceRow row : rows) {
            try {
                if (row.invoiceDate().isBefore(payment.getSubmittedDate())) {
                    throw new IllegalArgumentException(
                            "Invoice date must be on or after the payment submitted date.");
                }
                if (StringUtils.hasText(row.filePath())) {
                    requireExtension(row.filePath(), INVOICE_EXTENSIONS, "Invoice file");
                    java.nio.file.Path source = files.resolve(row.filePath());
                    totalAttachmentSize = checkedTotalSize(totalAttachmentSize, source);
                    resolved.add(new PathRow<>(row, source));
                } else {
                    resolved.add(new PathRow<>(row, null));
                }
            } catch (IOException | IllegalArgumentException | ResponseStatusException exception) {
                errors.add("Row " + row.rowNumber() + ": " + exception.getMessage());
            }
        }
        rejectRowsWithErrors(errors);

        List<String> storedPaths = new ArrayList<>();
        try {
            List<Invoice> imported = new ArrayList<>();
            for (PathRow<InvoiceRow> entry : resolved) {
                LocalImportFileStore.StoredFile stored = entry.file() == null
                        ? null : files.copyIntoUploads(entry.file());
                if (stored != null) storedPaths.add(stored.path());
                InvoiceRow row = entry.row();
                imported.add(new Invoice(row.invoiceNumber(), row.invoiceDate(), row.utrNumber(),
                        stored == null ? null : stored.originalName(),
                        stored == null ? null : stored.path(), payment));
            }
            invoices.saveAllAndFlush(imported);
            return new ImportResult(imported.size());
        } catch (IOException | RuntimeException exception) {
            deleteStoredFiles(storedPaths, exception);
            throw exception;
        }
    }

    private Team teamForImport(AppUser user, String requestedTeam) {
        if (!"ADMIN".equals(user.getRole())) return user.getTeam();
        if (!StringUtils.hasText(requestedTeam)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Select a team for this payment import.");
        }
        try {
            return Team.valueOf(requestedTeam.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid team.");
        }
    }

    private List<PaymentRow> readPaymentRows(MultipartFile workbook) throws IOException {
        return readRows(workbook, headers -> {
            int date = headers.require("Date submitted", "datesubmitted", "submitteddate");
            int type = headers.require("Type", "type");
            int details = headers.require("Details", "details");
            int po = headers.require("PO Number", "ponumber", "po");
            int note = headers.require("Payment Note (local directory path)",
                    "paymentnotefile", "paymentnote", "paymentnotepath", "paymentnotelocalpath",
                    "paymentnotelocaldirectorypath");
            return (row, formatter, evaluator) -> {
                LocalDate submittedDate = dateValue(row.getCell(date), formatter, evaluator);
                PaymentType paymentType = enumValue(row, type, formatter, evaluator, PaymentType.class);
                String description = cellText(row, details, formatter, evaluator);
                String poNumber = cellText(row, po, formatter, evaluator);
                String path = cellText(row, note, formatter, evaluator);
                if (!StringUtils.hasText(description) || description.length() > 2000) {
                    throw new IllegalArgumentException("Details are required and must be 2000 characters or fewer.");
                }
                if (poNumber.length() > 120) {
                    throw new IllegalArgumentException("PO Number must be 120 characters or fewer.");
                }
                return new PaymentRow(row.getRowNum() + 1, submittedDate, paymentType,
                        description, emptyToNull(poNumber), path);
            };
        });
    }

    private List<InvoiceRow> readInvoiceRows(MultipartFile workbook) throws IOException {
        return readRows(workbook, headers -> {
            int number = headers.require("invoice_no", "invoiceno", "invoicenumber");
            int date = headers.require("invoice_date", "invoicedate");
            int utr = headers.require("UTR_no", "utrno", "utrnumber");
            int file = headers.require("invoice file (local directory path)",
                    "invoice_file", "invoicefile", "invoicefilepath", "invoicefilelocationoflocaldirectory",
                    "invoicefilelocaldirectorypath");
            return (row, formatter, evaluator) -> {
                String invoiceNumber = cellText(row, number, formatter, evaluator);
                if (!StringUtils.hasText(invoiceNumber) || invoiceNumber.length() > 120) {
                    throw new IllegalArgumentException("invoice_no is required and must be 120 characters or fewer.");
                }
                String utrNumber = cellText(row, utr, formatter, evaluator);
                if (utrNumber.length() > 120) {
                    throw new IllegalArgumentException("UTR_no must be 120 characters or fewer.");
                }
                return new InvoiceRow(row.getRowNum() + 1, invoiceNumber,
                        dateValue(row.getCell(date), formatter, evaluator), emptyToNull(utrNumber),
                        cellText(row, file, formatter, evaluator));
            };
        });
    }

    private <T extends ParsedRow> List<T> readRows(MultipartFile upload, HeaderMapper<T> mapper)
            throws IOException {
        if (upload == null || upload.isEmpty() || upload.getSize() > MAX_WORKBOOK_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Upload a non-empty .xlsx workbook no larger than 15 MB.");
        }
        String filename = upload.getOriginalFilename();
        if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only .xlsx Excel workbooks are supported.");
        }
        try (var input = upload.getInputStream(); Workbook workbook = WorkbookFactory.create(input)) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new IllegalArgumentException("The workbook has no worksheets.");
            }
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet.getLastRowNum() > MAX_ROWS) {
                throw new IllegalArgumentException("A workbook can contain at most " + MAX_ROWS + " data rows.");
            }
            Row headerRow = sheet.getRow(0);
            if (headerRow == null) throw new IllegalArgumentException("The first row must contain column headers.");
            DataFormatter formatter = new DataFormatter();
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            Headers headers = Headers.from(headerRow, formatter, evaluator);
            RowReader<T> reader = mapper.create(headers);
            List<T> result = new ArrayList<>();
            List<String> errors = new ArrayList<>();
            for (int index = 1; index <= sheet.getLastRowNum(); index++) {
                Row row = sheet.getRow(index);
                if (row == null || isBlank(row, formatter, evaluator)) continue;
                try {
                    result.add(reader.read(row, formatter, evaluator));
                } catch (IllegalArgumentException exception) {
                    errors.add("Row " + (index + 1) + ": " + exception.getMessage());
                }
            }
            rejectRowsWithErrors(errors);
            if (result.isEmpty()) throw new IllegalArgumentException("The worksheet contains no data rows.");
            return result;
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Could not import workbook: " + exception.getMessage(), exception);
        }
    }

    private LocalDate dateValue(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (cell == null) throw new IllegalArgumentException("A date cell is required.");
        CellValue evaluated = evaluator.evaluate(cell);
        if (evaluated != null && evaluated.getCellType() == CellType.NUMERIC
                && DateUtil.isCellDateFormatted(cell)) {
            return DateUtil.getLocalDateTime(evaluated.getNumberValue()).toLocalDate();
        }
        String value = formatter.formatCellValue(cell, evaluator).trim();
        List<DateTimeFormatter> formats = List.of(
                DateTimeFormatter.ISO_LOCAL_DATE,
                DateTimeFormatter.ofPattern("d/M/uuuu", Locale.ROOT),
                DateTimeFormatter.ofPattern("d-M-uuuu", Locale.ROOT),
                DateTimeFormatter.ofPattern("d-MMM-uuuu", Locale.ENGLISH));
        for (DateTimeFormatter format : formats) {
            try {
                return LocalDate.parse(value, format);
            } catch (DateTimeParseException ignored) {
                // Try the next supported spreadsheet date format.
            }
        }
        throw new IllegalArgumentException("Use an Excel date cell or a date in yyyy-MM-dd format.");
    }

    private <T extends Enum<T>> T enumValue(Row row, int column, DataFormatter formatter,
                                            FormulaEvaluator evaluator, Class<T> enumType) {
        String value = cellText(row, column, formatter, evaluator);
        try {
            return Enum.valueOf(enumType, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Type must be Revenue or Expenditure.");
        }
    }

    private String cellText(Row row, int column, DataFormatter formatter, FormulaEvaluator evaluator) {
        Cell cell = row.getCell(column);
        return cell == null ? "" : formatter.formatCellValue(cell, evaluator).trim();
    }

    private boolean isBlank(Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
        for (Cell cell : row) {
            if (StringUtils.hasText(formatter.formatCellValue(cell, evaluator))) return false;
        }
        return true;
    }

    private void requireExtension(String path, Set<String> extensions, String label) {
        String lower = path.trim().toLowerCase(Locale.ROOT);
        if (extensions.stream().noneMatch(lower::endsWith)) {
            throw new IllegalArgumentException(label + " must be " + String.join(", ", extensions) + ".");
        }
    }

    private long checkedTotalSize(long currentTotal, java.nio.file.Path file) throws IOException {
        long size = Files.size(file);
        if (size > MAX_TOTAL_ATTACHMENT_SIZE - currentTotal) {
            throw new IllegalArgumentException("Combined attachment size must not exceed 512 MB per workbook.");
        }
        return currentTotal + size;
    }

    private String emptyToNull(String value) {
        return StringUtils.hasText(value) ? value : null;
    }

    private void rejectRowsWithErrors(List<String> errors) {
        if (!errors.isEmpty()) {
            int shown = Math.min(errors.size(), 20);
            String message = String.join(" ", errors.subList(0, shown));
            if (errors.size() > shown) message += " Additional invalid rows: " + (errors.size() - shown) + ".";
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Nothing was imported. Fix these workbook errors: " + message);
        }
    }

    private void deleteStoredFiles(List<String> storedPaths, Exception original) {
        for (String path : storedPaths) {
            try {
                files.deleteStoredFile(path);
            } catch (IOException cleanupFailure) {
                original.addSuppressed(cleanupFailure);
            }
        }
    }

    public record ImportResult(int importedCount) {}
    private record PaymentRow(int rowNumber, LocalDate submittedDate, PaymentType type, String details,
                              String poNumber, String filePath) implements ParsedRow {}
    private record InvoiceRow(int rowNumber, String invoiceNumber, LocalDate invoiceDate,
                              String utrNumber, String filePath) implements ParsedRow {}
    private record PathRow<T extends ParsedRow>(T row, java.nio.file.Path file) {}
    private interface ParsedRow {}
    private interface RowReader<T extends ParsedRow> {
        T read(Row row, DataFormatter formatter, FormulaEvaluator evaluator);
    }
    private interface HeaderMapper<T extends ParsedRow> {
        RowReader<T> create(Headers headers);
    }
    private record Headers(Map<String, Integer> columns) {
        static Headers from(Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
            Map<String, Integer> columns = new HashMap<>();
            for (Cell cell : row) {
                String key = normalize(formatter.formatCellValue(cell, evaluator));
                if (!key.isEmpty()) columns.putIfAbsent(key, cell.getColumnIndex());
            }
            return new Headers(columns);
        }

        int require(String label, String... aliases) {
            for (String alias : aliases) {
                Integer column = columns.get(normalize(alias));
                if (column != null) return column;
            }
            throw new IllegalArgumentException("Missing required column: " + label + ".");
        }

        private static String normalize(String value) {
            return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        }
    }
}
