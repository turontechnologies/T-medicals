package com.turontechnologies.tmedicals.modules.billing.paystack;

import com.turontechnologies.tmedicals.common.exception.ApiException;
import com.turontechnologies.tmedicals.config.AppProperties;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Paystack's REST API over the JDK HTTP client. The secret key never leaves the server. */
@Slf4j
@Component
public class HttpPaystackClient implements PaystackClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    private final AppProperties.Paystack config;
    private final JsonMapper json;
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public HttpPaystackClient(AppProperties props, JsonMapper json) {
        this.config = props.paystack();
        this.json = json;
    }

    @Override
    public String initialize(String reference, long amountKobo, String email, String currency) {
        String body = json.writeValueAsString(Map.of(
                "reference", reference, "amount", amountKobo, "email", email, "currency", currency));
        HttpResponse<String> res = send(request("/transaction/initialize")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .header("Content-Type", "application/json")
                .build());
        JsonNode root = parse(res);
        if (res.statusCode() / 100 != 2 || !root.path("status").asBoolean(false)) {
            log.warn("Paystack initialize refused {}: {} {}", reference, res.statusCode(),
                    root.path("message").asString(""));
            throw new PaystackUnavailableException();
        }
        return root.path("data").path("access_code").asString();
    }

    @Override
    public Verification verify(String reference) {
        HttpResponse<String> res = send(
                request("/transaction/verify/" + URLEncoder.encode(reference, StandardCharsets.UTF_8)).GET().build());
        JsonNode root = parse(res);
        if (res.statusCode() == 404 || (res.statusCode() == 400 && !root.path("status").asBoolean(true))) {
            return Verification.notFound();
        }
        if (res.statusCode() / 100 != 2) {
            log.warn("Paystack verify failed {}: {}", reference, res.statusCode());
            throw new PaystackUnavailableException();
        }
        JsonNode data = root.path("data");
        return new Verification(true, data.path("status").asString(""), data.path("amount").asLong(0),
                data.path("currency").asString(""));
    }

    private HttpRequest.Builder request(String path) {
        if (!config.configured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Online payments aren’t set up yet.");
        }
        return HttpRequest.newBuilder(URI.create(config.baseUrl() + path))
                .timeout(TIMEOUT)
                .header("Authorization", "Bearer " + config.secretKey())
                .header("Accept", "application/json");
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            log.warn("Paystack unreachable: {}", e.toString());
            throw new PaystackUnavailableException();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PaystackUnavailableException();
        }
    }

    private JsonNode parse(HttpResponse<String> res) {
        try {
            return json.readTree(res.body());
        } catch (RuntimeException e) {
            log.warn("Paystack sent a body that isn't JSON (HTTP {})", res.statusCode());
            throw new PaystackUnavailableException();
        }
    }
}
