package com.dosh.ecommerce.paymentservice;

import com.sun.net.httpserver.HttpServer;
import com.dosh.ecommerce.paymentservice.client.DiscountClient;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The discount client against a real HTTP server: answers, refusals and outages. */
class DiscountClientTest {

    private HttpServer server;
    private final AtomicReference<String> lastKey = new AtomicReference<>();
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String response = "{\"code\":\"SAVE10\",\"label\":\"10% off\",\"discountCents\":800}";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            lastKey.set(exchange.getRequestHeaders().getFirst("X-Internal-Api-Key"));
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) {
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private DiscountClient client(String key) {
        return new DiscountClient(RestClient.builder(), "http://127.0.0.1:" + server.getAddress().getPort(), key);
    }

    @Test
    void quotesAndRedemptionsCarryTheInternalKey() {
        DiscountClient.Quote quote = client("k1").quote("SAVE10", 8000, "a@example.com", null);
        assertThat(quote.discountCents()).isEqualTo(800);
        assertThat(lastKey.get()).isEqualTo("k1");
        assertThat(lastBody.get()).contains("\"subtotalCents\":8000").contains("\"code\":\"SAVE10\"");

        client("k1").redeem("order-7", "SAVE10", 8000, "a@example.com", "jane");
        assertThat(lastBody.get()).contains("\"orderRef\":\"order-7\"").contains("\"confirmed\":false");

        status = 204;
        response = "";
        assertThat(client("k1").confirm("order-7")).isTrue();
        assertThat(client("k1").release("order-7")).isTrue();
    }

    @Test
    void refusalsKeepTheReasonAndOutagesSaySo() {
        status = 422;
        response = "{\"error\":\"This code has expired.\",\"details\":{\"discountCode\":\"This code has expired.\"}}";
        assertThatThrownBy(() -> client("k1").quote("OLD", 100, null, null))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus().value()).isEqualTo(422);
                    assertThat(e.getMessage()).isEqualTo("This code has expired.");
                });

        status = 400;
        response = "{\"error\":\"Invalid request\"}";
        assertThatThrownBy(() -> client("k1").quote("x y", 100, null, null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage()).isEqualTo("This code is not valid."));

        status = 500;
        response = "{}";
        assertThatThrownBy(() -> client("k1").quote("SAVE10", 100, null, null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(503));
        assertThat(client("k1").confirm("order-7")).isFalse();

        // no key configured: never call, never pretend
        assertThatThrownBy(() -> client("").quote("SAVE10", 100, null, null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(503));
        assertThat(client("").release("order-7")).isFalse();

        server.stop(0);
        status = 200;
        assertThatThrownBy(() -> client("k1").quote("SAVE10", 100, null, null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(503));
    }
}
