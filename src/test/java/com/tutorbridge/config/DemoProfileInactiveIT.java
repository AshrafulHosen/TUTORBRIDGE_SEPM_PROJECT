package com.tutorbridge.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.tutorbridge.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

class DemoProfileInactiveIT extends IntegrationTest {
    @Autowired private ApplicationContext context;

    @Test
    void ordinaryTestProfileDoesNotRegisterDemoSeeder() {
        assertThat(context.getBeansOfType(DemoDataSeeder.class)).isEmpty();
    }
}
