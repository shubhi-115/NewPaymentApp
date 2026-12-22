package com.paymenttracker.invoice;

import static org.assertj.core.api.Assertions.assertThat;

import com.paymenttracker.payment.PaymentRecord;
import com.paymenttracker.payment.PaymentType;
import com.paymenttracker.user.Team;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class InvoiceAuditTimestampTest {
    @Test
    void initializesAndRefreshesAuditTimestamps() {
        var payment = new PaymentRecord(LocalDate.now().minusDays(2), "note.pdf", "/uploads/note",
                PaymentType.REVENUE, "Details", null, Team.MBS, "1234567");
        var invoice = new Invoice("INV-1", LocalDate.now().minusDays(1), null, null, null, payment);

        invoice.setCreationTimestamps();
        Instant createdAt = invoice.getCreatedAt();
        invoice.setUpdatedTimestamp();

        assertThat(createdAt).isNotNull();
        assertThat(invoice.getUpdatedAt()).isAfterOrEqualTo(createdAt);
    }
}
