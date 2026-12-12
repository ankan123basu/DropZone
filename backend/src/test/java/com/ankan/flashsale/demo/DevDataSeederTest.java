package com.ankan.flashsale.demo;

import static org.assertj.core.api.Assertions.assertThat;

import com.ankan.flashsale.AbstractIntegrationTest;
import com.ankan.flashsale.auth.AuthService;
import com.ankan.flashsale.auth.LoginRequest;
import com.ankan.flashsale.auth.Role;
import com.ankan.flashsale.auth.UserRepository;
import com.ankan.flashsale.demo.DevDataProperties.Account;
import com.ankan.flashsale.product.ProductRepository;
import com.ankan.flashsale.sale.SaleRepository;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.security.crypto.password.PasswordEncoder;

class DevDataSeederTest extends AbstractIntegrationTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private UserRepository users;

    @Autowired
    private ProductRepository products;

    @Autowired
    private SaleRepository sales;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuthService authService;

    @Autowired
    private Clock clock;

    @Test
    void seedsOnceAndTheAccountsWork() {
        var admin = new Account("admin-" + UUID.randomUUID() + "@example.com", "admin-password");
        var user = new Account("user-" + UUID.randomUUID() + "@example.com", "user-password");
        var seeder = new DevDataSeeder(
                new DevDataProperties(admin, user), users, products, sales, passwordEncoder, clock);

        seeder.seed();
        long usersAfterFirst = users.count();
        long salesAfterFirst = sales.count();
        seeder.seed();

        assertThat(users.count()).isEqualTo(usersAfterFirst);
        assertThat(sales.count()).isEqualTo(salesAfterFirst);
        assertThat(sales.findLiveAndUpcoming(clock.instant())).isNotEmpty();
        assertThat(login(admin)).isEqualTo(Role.ADMIN);
        assertThat(login(user)).isEqualTo(Role.USER);
    }

    @Test
    void isAbsentOutsideTheDevProfile() {
        assertThat(context.getBeanProvider(DevDataSeeder.class).getIfAvailable()).isNull();
    }

    private Role login(Account account) {
        return authService.login(new LoginRequest(account.email(), account.password())).role();
    }
}
