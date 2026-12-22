package com.paymenttracker;

import com.paymenttracker.user.AppUser;
import com.paymenttracker.user.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.boot.web.servlet.support.SpringBootServletInitializer;

@SpringBootApplication
public class PaymentTrackerApplication extends SpringBootServletInitializer {
    public static void main(String[] args) {
        SpringApplication.run(PaymentTrackerApplication.class, args);
    }

    @Override
    protected SpringApplicationBuilder configure(SpringApplicationBuilder application) {
        return application.sources(PaymentTrackerApplication.class);
    }

    @Bean
    CommandLineRunner createConfiguredAdmin(
            UserRepository users,
            PasswordEncoder passwordEncoder,
            @Value("${app.admin.pf-number:}") String pfNumber,
            @Value("${app.admin.password:}") String password) {
        return args -> {
            if (pfNumber.isBlank() && password.isBlank()) return;
            if (pfNumber.isBlank() || password.isBlank()) {
                throw new IllegalStateException("Set both ADMIN_PF_NUMBER and ADMIN_PASSWORD to configure the admin.");
            }
            if (!pfNumber.matches("[0-9]{7}")) {
                throw new IllegalStateException("ADMIN_PF_NUMBER must contain exactly seven digits.");
            }
            String normalizedPfNumber = pfNumber.trim();
            var existing = users.findByPfNumber(normalizedPfNumber);
            if (existing.isEmpty()) {
                users.save(new AppUser(normalizedPfNumber, passwordEncoder.encode(password), null, "ADMIN"));
            } else if (!"ADMIN".equals(existing.get().getRole())) {
                throw new IllegalStateException("Configured ADMIN_PF_NUMBER is already assigned to a non-admin account.");
            }
        };
    }
}
