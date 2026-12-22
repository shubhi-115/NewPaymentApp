package com.paymenttracker.invoice;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {
    Optional<Invoice> findByIdAndPaymentRecordId(Long id, Long paymentRecordId);
}
