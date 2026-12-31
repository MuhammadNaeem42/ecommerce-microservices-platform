package com.dosh.ecommerce.selleraccountservice.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Opens shops again on the day their holiday ends (in the store's time zone). */
@Component
public class HolidayJob {

    private static final Logger log = LoggerFactory.getLogger(HolidayJob.class);

    private final ShopService shops;

    public HolidayJob(ShopService shops) {
        this.shops = shops;
    }

    @Scheduled(fixedDelayString = "${sellers.holiday-check-ms:600000}", initialDelayString = "${sellers.holiday-initial-delay-ms:60000}")
    public void run() {
        try {
            shops.endFinishedHolidays();
        } catch (RuntimeException e) {
            log.warn("Ending finished holidays failed (will try again): {}", e.getMessage());
        }
    }
}
