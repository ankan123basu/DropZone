package com.ankan.flashsale.common.role;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

class AppRoleTest {

    @ApiOnly
    static class SomeController {
    }

    @WorkerOnly
    static class SomeConsumer {
    }

    @Configuration
    @EnableConfigurationProperties(RoleProperties.class)
    @Import({SomeController.class, SomeConsumer.class})
    static class Config {
    }

    private final ApplicationContextRunner app = new ApplicationContextRunner().withUserConfiguration(Config.class);

    @ParameterizedTest
    @CsvSource({"api, 1, 0", "worker, 0, 1", "WORKER, 0, 1", "all, 1, 1"})
    void eachRoleGetsItsOwnBeans(String role, int controllers, int consumers) {
        app.withPropertyValues("dropzone.role=" + role).run(context -> {
            assertThat(context.getBeansOfType(SomeController.class)).hasSize(controllers);
            assertThat(context.getBeansOfType(SomeConsumer.class)).hasSize(consumers);
        });
    }

    @Test
    void aMisspelledRoleStopsStartup() {
        app.withPropertyValues("dropzone.role=wroker").run(context -> assertThat(context).hasFailed());
    }
}
