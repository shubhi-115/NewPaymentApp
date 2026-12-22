package com.paymenttracker.payment;

import com.paymenttracker.invoice.Invoice;
import com.paymenttracker.user.AppUser;
import com.paymenttracker.user.Team;
import com.paymenttracker.user.UserRepository;
import java.io.IOException;
import java.time.LocalDate;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class PaymentService {
    private static final Logger logger = LoggerFactory.getLogger(PaymentService.class);
    private final PaymentRepository payments;
    private final UserRepository users;
    private final Path uploadDirectory;

    public PaymentService(PaymentRepository payments, UserRepository users,
                          @Value("${app.upload-dir}") String uploadDirectory) {
        this.payments = payments;
        this.users = users;
        this.uploadDirectory = Paths.get(uploadDirectory).toAbsolutePath().normalize();
    }

    @Transactional(readOnly = true)
    public List<PaymentRecord> list(String pfNumber, String requestedTeam) {
        AppUser user = user(pfNumber);
        if (!isAdmin(user)) return payments.findByTeamOrderBySubmittedDateDescIdDesc(user.getTeam());
        if (!StringUtils.hasText(requestedTeam) || "ALL".equalsIgnoreCase(requestedTeam.trim())) {
            return payments.findAllByOrderBySubmittedDateDescIdDesc();
        }
        try {
            Team team = Team.valueOf(requestedTeam.trim().toUpperCase(Locale.ROOT));
            return payments.findByTeamOrderBySubmittedDateDescIdDesc(team);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid team.");
        }
    }

    @Transactional
    public PaymentRecord create(String pfNumber, String requestedTeam, CreatePaymentRequest request,
                                MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Upload a payment note file.");
        }
        if (request.submittedDate() == null || !request.submittedDate().isBefore(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date submitted must be before today.");
        }
        AppUser user = user(pfNumber);
        Team team = user.getTeam();
        if (isAdmin(user)) {
            if (!StringUtils.hasText(requestedTeam)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a team for this record.");
            }
            try {
                team = Team.valueOf(requestedTeam.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid team.");
            }
        }
        StoredFile storedFile = store(file, "payment-note");
        return payments.save(new PaymentRecord(request.submittedDate(), storedFile.originalName(), storedFile.path(),
                request.type(), request.details().trim(),
                StringUtils.hasText(request.poNumber()) ? request.poNumber().trim() : null,
                team, user.getPfNumber()));
    }

    @Transactional
    public PaymentRecord update(String pfNumber, Long id, String requestedTeam, CreatePaymentRequest request,
                                MultipartFile replacementFile) throws IOException {
        if (request.submittedDate() == null || !request.submittedDate().isBefore(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date submitted must be before today.");
        }
        PaymentRecord payment = get(pfNumber, id);
        if (payment.getInvoices().stream()
                .anyMatch(invoice -> invoice.getInvoiceDate().isBefore(request.submittedDate()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Payment date cannot be later than an existing invoice date.");
        }
        AppUser user = user(pfNumber);
        Team team = payment.getTeam();
        if (isAdmin(user) && StringUtils.hasText(requestedTeam)) {
            try {
                team = Team.valueOf(requestedTeam.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid team.");
            }
        }

        StoredFile replacement = replacementFile == null || replacementFile.isEmpty()
                ? null : store(replacementFile, "payment-note");
        String oldStoragePath = payment.getNoteStoragePath();
        payment.update(request.submittedDate(),
                replacement == null ? payment.getNoteFileName() : replacement.originalName(),
                replacement == null ? oldStoragePath : replacement.path(),
                request.type(), request.details().trim(),
                StringUtils.hasText(request.poNumber()) ? request.poNumber().trim() : null, team);
        try {
            PaymentRecord saved = payments.saveAndFlush(payment);
            if (replacement != null && StringUtils.hasText(oldStoragePath)) deleteAfterCommit(oldStoragePath);
            return saved;
        } catch (RuntimeException exception) {
            if (replacement != null) {
                try {
                    deleteStoredFile(replacement.path());
                } catch (IOException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
            }
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public PaymentRecord get(String pfNumber, Long id) {
        AppUser user = user(pfNumber);
        return (isAdmin(user) ? payments.findById(id)
                : payments.findByIdAndTeam(id, user.getTeam()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment record not found."));
    }

    @Transactional(readOnly = true)
    public Resource paymentNote(String pfNumber, Long id) throws IOException {
        PaymentRecord payment = get(pfNumber, id);
        return storedFile(payment.getNoteStoragePath());
    }

    public StoredFile storeInvoiceFile(MultipartFile file) throws IOException {
        return store(file, "invoice");
    }

    public Resource storedFile(String storedPath) throws IOException {
        Path path = Paths.get(storedPath).normalize();
        if (!path.startsWith(uploadDirectory) || !Files.isRegularFile(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Uploaded file not found.");
        }
        Resource resource = new UrlResource(path.toUri());
        if (!resource.exists() || !resource.isReadable()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment note file not found.");
        }
        return resource;
    }

    public void deleteStoredFile(String storedPath) throws IOException {
        Path path = Paths.get(storedPath).toAbsolutePath().normalize();
        if (path.startsWith(uploadDirectory)) Files.deleteIfExists(path);
    }

    public void deleteAfterCommit(String storedPath) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    deleteStoredFile(storedPath);
                } catch (IOException exception) {
                    logger.error("Could not remove a replaced upload after saving its replacement.", exception);
                }
            }
        });
    }

    private StoredFile store(MultipartFile file, String fallbackName) throws IOException {
        if (file == null || file.isEmpty()) return null;
        String originalName = StringUtils.cleanPath(file.getOriginalFilename() == null
                ? fallbackName : file.getOriginalFilename());
        if (originalName.contains("..") || originalName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid upload filename.");
        }
        Files.createDirectories(uploadDirectory);
        Path target = uploadDirectory.resolve(UUID.randomUUID().toString()).normalize();
        if (!target.startsWith(uploadDirectory)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid upload filename.");
        }
        file.transferTo(target);
        return new StoredFile(originalName, target.toString());
    }

    private AppUser user(String pfNumber) {
        return users.findByPfNumber(pfNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User account not found."));
    }

    private boolean isAdmin(AppUser user) {
        return "ADMIN".equals(user.getRole());
    }

    public record CreatePaymentRequest(java.time.LocalDate submittedDate, PaymentType type,
                                       String details, String poNumber) {}

    public record StoredFile(String originalName, String path) {}
}
