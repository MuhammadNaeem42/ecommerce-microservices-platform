package com.dosh.ecommerce.financeservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * The marketplace's money: the commission the store takes, what each shop has earned (a ledger per shop), the
 * shops' bank details and their payouts, which the store's admins pay and record.
 */
@SpringBootApplication
@EnableScheduling
public class FinanceServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(FinanceServiceApplication.class, args);
    }
}
