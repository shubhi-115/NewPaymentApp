package com.paymenttracker.user;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByPfNumber(String pfNumber);
    boolean existsByPfNumber(String pfNumber);
    long countByRoleAndActiveTrue(String role);
}
