package com.dosh.ecommerce.commondataservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class CommonDataServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CommonDataServiceApplication.class, args);
    }
}
