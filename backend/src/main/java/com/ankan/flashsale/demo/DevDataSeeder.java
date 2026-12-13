package com.ankan.flashsale.demo;

import com.ankan.flashsale.auth.Role;
import com.ankan.flashsale.auth.User;
import com.ankan.flashsale.auth.UserRepository;
import com.ankan.flashsale.demo.DevDataProperties.Account;
import com.ankan.flashsale.common.role.WorkerOnly;
import com.ankan.flashsale.product.Product;
import com.ankan.flashsale.product.ProductRepository;
import com.ankan.flashsale.sale.Sale;
import com.ankan.flashsale.sale.SaleRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates an admin, a demo user and a demo sale, so that a fresh checkout is usable straight away. It adds only what
 * is missing, so restarting the app changes nothing.
 *
 * <p>Never in production: the passwords are public, in {@code .env.example}. Only the worker does it, because several API
 * instances starting together would all try to create the same accounts.
 */
@Component
@Profile({"dev", "docker"})
@WorkerOnly
public class DevDataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);

    private final DevDataProperties properties;
    private final UserRepository users;
    private final ProductRepository products;
    private final SaleRepository sales;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public DevDataSeeder(
            DevDataProperties properties,
            UserRepository users,
            ProductRepository products,
            SaleRepository sales,
            PasswordEncoder passwordEncoder,
            Clock clock) {
        this.properties = properties;
        this.users = users;
        this.products = products;
        this.sales = sales;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void seed() {
        createAccount(properties.admin(), Role.ADMIN);
        createAccount(properties.user(), Role.USER);
        createSale();
    }

    private void createAccount(Account account, Role role) {
        if (!users.existsByEmail(account.email())) {
            users.save(new User(
                    account.email(), passwordEncoder.encode(account.password()), role, clock.instant()));
            log.info("Created {} account {}", role, account.email());
        }
    }

    private void createSale() {
        Instant now = clock.instant();
        if (!sales.findLiveAndUpcoming(now).isEmpty()) {
            return;
        }
        Product product = products.save(new Product(
                "DropZone One", "Limited demo sneaker. 50 pairs, one per person.", null, 1_299_900, now));
        Sale sale = sales.save(new Sale(
                product, 50, 1, now.plus(Duration.ofMinutes(2)), now.plus(Duration.ofDays(1)), now));
        log.info("Created demo sale {}, starting at {}", sale.getId(), sale.getStartsAt());
    }
}
