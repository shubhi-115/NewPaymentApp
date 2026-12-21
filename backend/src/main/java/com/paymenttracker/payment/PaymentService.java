package com.paymenttracker.payment;

import com.paymenttracker.invoice.Invoice;
import com.paymenttracker.user.AppUser;
import com.paymenttracker.user.Team;
import com.paymenttracker.user.UserRepository;
import java.io.IOException;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentService {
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
    public List<PaymentRecord> list(String username) {
        AppUser user = user(username);
        return isAdmin(user) ? payments.findAllByOrderBySubmittedDateDescIdDesc()
                : payments.findByTeamOrderBySubmittedDateDescIdDesc(user.getTeam());
    }

    @Transactional
    public PaymentRecord create(String username, String requestedTeam, CreatePaymentRequest request,
                                MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Upload a payment note file.");
        }
        AppUser user = user(username);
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
        String originalName = StringUtils.cleanPath(file.getOriginalFilename() == null
                ? "payment-note" : file.getOriginalFilename());
        if (originalName.contains("..")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment note filename.");
        }
        Files.createDirectories(uploadDirectory);
        Path target = uploadDirectory.resolve(UUID.randomUUID().toString()).normalize();
        if (!target.startsWith(uploadDirectory)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment note filename.");
        }
        file.transferTo(target);
        return payments.save(new PaymentRecord(request.submittedDate(), originalName, target.toString(),
                request.type(), request.details().trim(),
                StringUtils.hasText(request.poNumber()) ? request.poNumber().trim() : null,
                team, user.getUsername()));
    }

    @Transactional(readOnly = true)
    public PaymentRecord get(String username, Long id) {
        AppUser user = user(username);
        return (isAdmin(user) ? payments.findById(id)
                : payments.findByIdAndTeam(id, user.getTeam()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment record not found."));
    }

    @Transactional(readOnly = true)
    public Resource paymentNote(String username, Long id) throws IOException {
        PaymentRecord payment = get(username, id);
        Path path = Paths.get(payment.getNoteStoragePath()).normalize();
        if (!path.startsWith(uploadDirectory) || !Files.isRegularFile(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment note file not found.");
        }
        Resource resource = new UrlResource(path.toUri());
        if (!resource.exists() || !resource.isReadable()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment note file not found.");
        }
        return resource;
    }

    private AppUser user(String username) {
        return users.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User account not found."));
    }

    private boolean isAdmin(AppUser user) {
        return "ADMIN".equals(user.getRole());
    }

    public record CreatePaymentRequest(java.time.LocalDate submittedDate, PaymentType type,
                                       String details, String poNumber) {}
}
