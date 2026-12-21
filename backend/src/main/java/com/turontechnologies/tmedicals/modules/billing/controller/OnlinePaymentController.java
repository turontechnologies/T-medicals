package com.turontechnologies.tmedicals.modules.billing.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.config.AppProperties;
import com.turontechnologies.tmedicals.modules.billing.dto.OnlineInitInput;
import com.turontechnologies.tmedicals.modules.billing.dto.OnlineInitResponse;
import com.turontechnologies.tmedicals.modules.billing.dto.ReferenceInput;
import com.turontechnologies.tmedicals.modules.billing.service.OnlinePaymentService;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Tag(name = "Online payments")
@RestController
@RequestMapping("${app.api.base-path}/payments")
public class OnlinePaymentController {

    private final OnlinePaymentService online;
    private final JsonMapper json;
    private final AppProperties.Paystack config;

    public OnlinePaymentController(OnlinePaymentService online, JsonMapper json, AppProperties props) {
        this.online = online;
        this.json = json;
        this.config = props.paystack();
    }

    @PostMapping("/online/initialize")
    public ApiResponse<OnlineInitResponse> initialize(@Valid @RequestBody OnlineInitInput input) {
        return ApiResponse.ok(online.initialize(input));
    }

    @PostMapping("/online/verify")
    public ResponseEntity<ApiResponse<?>> verify(@Valid @RequestBody ReferenceInput input) {
        var outcome = online.verify(input.reference().trim());
        return switch (outcome.status()) {
            case SUCCESSFUL -> ResponseEntity.ok(ApiResponse.ok("Payment received.", outcome.result()));
            case PENDING -> ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.ok(
                    "We’re still waiting for Paystack to confirm this payment.", Map.of("status", "Pending")));
            case FAILED -> ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED)
                    .body(ApiResponse.error("The payment didn’t go through. No money was taken.", null));
        };
    }

    /** Called by Paystack. Public, so the signature is the only proof it came from Paystack. */
    @Hidden
    @PostMapping("/paystack/webhook")
    public ResponseEntity<Void> webhook(
            @RequestBody byte[] body,
            @RequestHeader(name = "x-paystack-signature", required = false) String signature) {
        if (!config.configured() || signature == null || !signatureMatches(body, signature)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        JsonNode event = json.readTree(body);
        if ("charge.success".equals(event.path("event").asString(""))) {
            String reference = event.path("data").path("reference").asString("");
            if (!reference.isBlank()) online.confirmFromWebhook(reference);
        }
        return ResponseEntity.ok().build();
    }

    private boolean signatureMatches(byte[] body, String signature) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(config.secretKey().getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            byte[] expected = HexFormat.of().formatHex(mac.doFinal(body)).getBytes(StandardCharsets.US_ASCII);
            return MessageDigest.isEqual(expected, signature.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII));
        } catch (java.security.GeneralSecurityException e) {
            log.error("Could not check a Paystack signature", e);
            return false;
        }
    }
}
