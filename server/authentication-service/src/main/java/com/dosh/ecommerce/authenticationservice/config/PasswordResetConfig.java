package com.dosh.ecommerce.authenticationservice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

@Configuration
public class PasswordResetConfig {

    /** Reset links are created and emailed off the request thread, so the answer comes back at once either way. */
    @Bean(destroyMethod = "")
    public Executor passwordResetExecutor(@Value("${password-reset.send-in-background:true}") boolean background) {
        return background ? Executors.newVirtualThreadPerTaskExecutor() : Runnable::run;
    }
}
