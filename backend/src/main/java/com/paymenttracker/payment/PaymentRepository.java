package com.paymenttracker.payment;

import com.paymenttracker.user.Team;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<PaymentRecord, Long> {
    List<PaymentRecord> findAllByOrderBySubmittedDateDescIdDesc();
    List<PaymentRecord> findByTeamOrderBySubmittedDateDescIdDesc(Team team);
    Optional<PaymentRecord> findByIdAndTeam(Long id, Team team);
}
