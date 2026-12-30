package com.dosh.ecommerce.financeservice;

import com.dosh.ecommerce.financeservice.exception.ApiException;
import com.dosh.ecommerce.financeservice.service.FieldCipher;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FieldCipherTest {

    @Test
    void encryptsWithAFreshNonceAndOnlyTheSameKeyReadsIt() {
        FieldCipher cipher = new FieldCipher("one key");
        String a = cipher.encrypt("PK36SCBL0000001123456702");
        String b = cipher.encrypt("PK36SCBL0000001123456702");
        assertThat(a).isNotEqualTo(b).startsWith("v1:").doesNotContain("6702");
        assertThat(cipher.decrypt(a)).isEqualTo("PK36SCBL0000001123456702");
        assertThatThrownBy(() -> new FieldCipher("another key").decrypt(a)).isInstanceOf(ApiException.class);
        // tampered: refused, never misread
        String tampered = a.substring(0, a.length() - 2) + (a.endsWith("A") ? "BB" : "AA");
        assertThatThrownBy(() -> cipher.decrypt(tampered)).isInstanceOf(ApiException.class);
        assertThat(new FieldCipher(" ").isConfigured()).isFalse();
        assertThatThrownBy(() -> new FieldCipher("").encrypt("x")).isInstanceOf(ApiException.class);
    }
}
