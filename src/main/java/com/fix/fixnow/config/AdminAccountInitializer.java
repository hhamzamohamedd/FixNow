package com.fix.fixnow.config;

import com.fix.fixnow.model.Role;
import com.fix.fixnow.model.User;
import com.fix.fixnow.repository.UserRepo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Creates a local demo admin only when the database has no admin account. */
@Configuration
public class AdminAccountInitializer {

    @Bean
    CommandLineRunner seedAdminAccount(
            UserRepo userRepo,
            PasswordEncoder passwordEncoder,
            @Value("${fixnow.demo-admin.email:${FIXNOW_ADMIN_EMAIL:admin@fixnow.local}}") String email,
            @Value("${fixnow.demo-admin.password:${FIXNOW_ADMIN_PASSWORD:Admin@12345}}") String password
    ) {
        return args -> {
            if (userRepo.existsByRole(Role.ADMIN)) {
                return;
            }

            User admin = new User();
            admin.setName("FixNow Administrator");
            admin.setEmail(email.trim().toLowerCase());
            admin.setPassword(passwordEncoder.encode(password));
            admin.setRole(Role.ADMIN);
            userRepo.save(admin);
        };
    }
}
