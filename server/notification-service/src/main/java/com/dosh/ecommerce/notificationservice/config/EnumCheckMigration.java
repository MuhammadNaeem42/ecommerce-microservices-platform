package com.dosh.ecommerce.notificationservice.config;

import com.dosh.ecommerce.notificationservice.entity.EmailKind;
import com.dosh.ecommerce.notificationservice.entity.EmailStatus;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * On MySQL, Hibernate guards enum columns with a CHECK constraint listing the values the enum had when the table
 * was made, and never updates it. Adding a kind of email later would then have every new email of that kind
 * refused. At start-up (after Hibernate has updated the tables) any such check that is missing a current value
 * is dropped; the column is still only written from the enum.
 */
@Component
public class EnumCheckMigration {

    private static final Logger log = LoggerFactory.getLogger(EnumCheckMigration.class);
    private static final Pattern SAFE_NAME = Pattern.compile("[A-Za-z0-9_]+");
    private static final Map<String, Enum<?>[]> COLUMNS = Map.of(
            "kind", EmailKind.values(),
            "status", EmailStatus.values());

    private final JdbcTemplate jdbc;

    // the factory is asked for so this runs once Hibernate has created or updated the tables
    public EnumCheckMigration(JdbcTemplate jdbc, EntityManagerFactory entityManagerFactory) {
        this.jdbc = jdbc;
    }

    @PostConstruct
    void dropOutdatedChecks() {
        try {
            String product = jdbc.execute((ConnectionCallback<String>) c -> c.getMetaData().getDatabaseProductName());
            if (product == null || !product.toLowerCase(Locale.ROOT).contains("mysql")) {
                return;
            }
            var checks = jdbc.queryForList("""
                    select cc.constraint_name as name, cc.check_clause as clause
                    from information_schema.check_constraints cc
                    join information_schema.table_constraints tc
                      on tc.constraint_schema = cc.constraint_schema and tc.constraint_name = cc.constraint_name
                    where tc.table_schema = database() and tc.table_name = 'email_message' and tc.constraint_type = 'CHECK'
                    """);
            for (var check : checks) {
                String name = String.valueOf(check.get("name"));
                String clause = String.valueOf(check.get("clause"));
                COLUMNS.forEach((column, values) -> {
                    if (isOutdated(clause, column, values) && SAFE_NAME.matcher(name).matches()) {
                        jdbc.execute("alter table email_message drop check `" + name + "`");
                        log.info("Dropped the outdated check {} on email_message.{}", name, column);
                    }
                });
            }
        } catch (RuntimeException e) {
            log.warn("Could not check email_message's enum constraints: {}", e.getMessage());
        }
    }

    /** A check on this column that does not allow every current value. MySQL keeps the quotes escaped (\'). */
    static boolean isOutdated(String clause, String column, Enum<?>[] values) {
        String plain = clause.replace("\\", "");
        return plain.contains("`" + column + "`") && Arrays.stream(values).anyMatch(v -> !plain.contains("'" + v.name() + "'"));
    }
}
