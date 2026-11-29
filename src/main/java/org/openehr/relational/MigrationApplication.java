package org.openehr.relational;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class MigrationApplication {

    public static void main(String[] args) {
        try (var context = SpringApplication.run(MigrationApplication.class, args)) {
            // Migration-only execution closes the pool once startup migrations complete.
        }
    }
}
