package com.dosh.ecommerce.notificationservice.config;

import com.dosh.ecommerce.notificationservice.entity.EmailKind;
import com.dosh.ecommerce.notificationservice.entity.EmailStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EnumCheckMigrationTest {

    @Test
    void onlyChecksMissingACurrentValueAreDropped() {
        // as MySQL keeps them, written when the table had only the first four kinds
        String oldKinds = "(`kind` in (_utf8mb4\\'ORDER_PLACED\\',_utf8mb4\\'ORDER_SHIPPED\\',"
                + "_utf8mb4\\'ORDER_CANCELLED\\',_utf8mb4\\'PASSWORD_RESET\\'))";
        String statuses = "(`status` in (_utf8mb4\\'PENDING\\',_utf8mb4\\'SENT\\',_utf8mb4\\'FAILED\\',_utf8mb4\\'EXPIRED\\'))";
        StringBuilder allKinds = new StringBuilder("(`kind` in (");
        for (EmailKind k : EmailKind.values()) {
            allKinds.append("_utf8mb4\\'").append(k.name()).append("\\',");
        }
        allKinds.append("))");

        assertThat(EnumCheckMigration.isOutdated(oldKinds, "kind", EmailKind.values())).isTrue();
        assertThat(EnumCheckMigration.isOutdated(allKinds.toString(), "kind", EmailKind.values())).isFalse();
        assertThat(EnumCheckMigration.isOutdated(statuses, "status", EmailStatus.values())).isFalse();
        assertThat(EnumCheckMigration.isOutdated(statuses, "kind", EmailKind.values())).isFalse();
    }
}
