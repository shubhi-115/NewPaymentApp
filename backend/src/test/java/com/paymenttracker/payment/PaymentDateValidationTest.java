package com.paymenttracker.payment;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.paymenttracker.invoice.InvoiceRepository;
import com.paymenttracker.user.Team;
import com.paymenttracker.user.UserRepository;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class PaymentDateValidationTest {
    @Test
    void rejectsPaymentSubmittedToday() {
        var paymentRepository = mock(PaymentRepository.class);
        var userRepository = mock(UserRepository.class);
        var service = new PaymentService(paymentRepository, userRepository,
                Path.of("target", "test-uploads").toString());
        var request = new PaymentService.CreatePaymentRequest(
                LocalDate.now(), PaymentType.EXPENDITURE, "Details", null);
        var file = new MockMultipartFile("paymentNote", "note.pdf", "application/pdf", new byte[] {1});

        assertThatThrownBy(() -> service.create("1234567", "MBS", request, file))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Date submitted must be before today");
    }

    @Test
    void acceptsInvoiceDatedOnPaymentSubmissionDate() throws Exception {
        var paymentService = mock(PaymentService.class);
        var invoiceRepository = mock(InvoiceRepository.class);
        LocalDate submittedDate = LocalDate.now().minusDays(2);
        var payment = new PaymentRecord(submittedDate, "note.pdf", "/unused/note",
                PaymentType.EXPENDITURE, "Details", null, Team.MBS, "1234567");
        when(paymentService.get("1234567", 1L)).thenReturn(payment);
        var service = new InvoiceService(paymentService, invoiceRepository);
        var request = new PaymentController.CreateInvoiceRequest("INV-1", submittedDate, null);

        org.assertj.core.api.Assertions.assertThatCode(() -> service.add("1234567", 1L, request, null))
                .doesNotThrowAnyException();
        org.mockito.Mockito.verify(invoiceRepository).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rejectsInvoiceDatedBeforePaymentSubmission() {
        var paymentService = mock(PaymentService.class);
        var invoiceRepository = mock(InvoiceRepository.class);
        LocalDate submittedDate = LocalDate.now().minusDays(2);
        var payment = new PaymentRecord(submittedDate, "note.pdf", "/unused/note",
                PaymentType.EXPENDITURE, "Details", null, Team.MBS, "1234567");
        when(paymentService.get("1234567", 1L)).thenReturn(payment);
        var service = new InvoiceService(paymentService, invoiceRepository);
        var request = new PaymentController.CreateInvoiceRequest("INV-1", submittedDate.minusDays(1), null);

        assertThatThrownBy(() -> service.add("1234567", 1L, request, null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Invoice date must be on or after the payment submitted date");
    }

    @Test
    void adminCanFilterRecordsToOneTeam() {
        var paymentRepository = mock(PaymentRepository.class);
        var userRepository = mock(UserRepository.class);
        when(userRepository.findByPfNumber("7654321"))
                .thenReturn(Optional.of(new com.paymenttracker.user.AppUser("7654321", "hash", null, "ADMIN")));
        when(paymentRepository.findByTeamOrderBySubmittedDateDescIdDesc(Team.IBS)).thenReturn(List.of());
        var service = new PaymentService(paymentRepository, userRepository,
                Path.of("target", "test-uploads").toString());

        assertThat(service.list("7654321", "IBS")).isEmpty();
        org.mockito.Mockito.verify(paymentRepository).findByTeamOrderBySubmittedDateDescIdDesc(Team.IBS);
    }
}
