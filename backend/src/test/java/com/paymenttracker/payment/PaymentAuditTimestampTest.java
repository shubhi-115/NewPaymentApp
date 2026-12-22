package com.paymenttracker.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.paymenttracker.user.Team;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class PaymentAuditTimestampTest {
    @Test
    void initializesAndRefreshesAuditTimestamps() {
        var payment = new PaymentRecord(LocalDate.now().minusDays(1), "note.pdf", "/uploads/note",
                PaymentType.REVENUE, "Details", null, Team.MBS, "1234567");

        payment.setCreationTimestamps();
        Instant createdAt = payment.getCreatedAt();
        payment.setUpdatedTimestamp();

        assertThat(createdAt).isNotNull();
        assertThat(payment.getUpdatedAt()).isAfterOrEqualTo(createdAt);
    }
}
