package com.dosh.ecommerce.financeservice.web;

import com.dosh.ecommerce.financeservice.dto.FinanceDtos.StatementView;
import com.dosh.ecommerce.financeservice.entity.EntryType;
import com.dosh.ecommerce.financeservice.exception.ApiException;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/** Request helpers shared by the seller's and the admins' finance pages. */
final class Months {

    private Months() {
    }

    static YearMonth parse(String month, ZoneId zone) {
        if (month == null || month.isBlank()) {
            return YearMonth.now(zone);
        }
        try {
            YearMonth m = YearMonth.parse(month.strip());
            if (m.getYear() < 2000 || m.getYear() > 2100) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Choose a month between 2000 and 2100.");
            }
            return m;
        } catch (DateTimeParseException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "The month looks like 2026-12.");
        }
    }

    static Set<EntryType> types(String types) {
        if (types == null || types.isBlank()) {
            return Set.of();
        }
        try {
            Set<EntryType> set = EnumSet.noneOf(EntryType.class);
            Arrays.stream(types.split(",")).map(t -> t.strip().toUpperCase(Locale.ROOT)).filter(t -> !t.isEmpty())
                    .forEach(t -> set.add(EntryType.valueOf(t)));
            return set;
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown entry type.");
        }
    }

    static ResponseEntity<String> csv(String name, StatementView statement, String body) {
        String file = "statement-" + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "")
                + "-" + statement.month() + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file).build().toString())
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body("\uFEFF" + body);
    }
}
