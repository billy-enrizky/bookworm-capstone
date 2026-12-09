package com.bookworm.config;

import com.bookworm.customer.Customer;
import com.bookworm.customer.CustomerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The seed creates the demo reader with no password hash. This initializer sets
 * one on first start from DEMO_PASSWORD, or generates a random password and
 * writes it to a gitignored file with owner-only permissions. The source and
 * the seed never contain a credential.
 */
@Component
@Profile("!test")
public class DemoAccountInitializer implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoAccountInitializer.class);
    private static final Path PASSWORD_FILE = Path.of("local_docs/run/demo-password.txt");

    private final CustomerRepository customers;
    private final PasswordEncoder encoder;
    private final String configuredPassword;

    public DemoAccountInitializer(CustomerRepository customers, PasswordEncoder encoder,
                                  @Value("${DEMO_PASSWORD:}") String configuredPassword) {
        this.customers = customers;
        this.encoder = encoder;
        this.configuredPassword = configuredPassword;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        Customer demo = customers.findByEmailIgnoreCase("reader@bookworm.test").orElse(null);
        if (demo == null) {
            log.warn("Demo reader is not in the seed");
            return;
        }
        if (demo.getPasswordHash() != null) {
            return;
        }
        boolean generated = configuredPassword == null || configuredPassword.isBlank();
        String password = generated ? randomPassword() : configuredPassword;
        demo.setPasswordHash(encoder.encode(password));
        customers.save(demo);
        if (generated) {
            Files.createDirectories(PASSWORD_FILE.getParent());
            Files.writeString(PASSWORD_FILE, password + System.lineSeparator());
            try {
                Files.setPosixFilePermissions(PASSWORD_FILE, EnumSet.of(
                        PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
            } catch (UnsupportedOperationException ignored) {
                // The file system has no POSIX permissions. The file is still local and gitignored.
            }
            log.info("Demo reader password generated at {}", PASSWORD_FILE.toAbsolutePath());
        } else {
            log.info("Demo reader password set from DEMO_PASSWORD");
        }
    }

    private static String randomPassword() {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        int digits = ThreadLocalRandom.current().nextInt(1000, 9999);
        return "Reader-" + token + "-" + digits;
    }
}
