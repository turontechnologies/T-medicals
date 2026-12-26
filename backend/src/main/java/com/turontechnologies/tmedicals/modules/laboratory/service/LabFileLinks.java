package com.turontechnologies.tmedicals.modules.laboratory.service;

import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Signed, short-lived links to result files, so an {@code <img>} or a new tab can open one
 * without a bearer token. The key is derived from the JWT secret and used only for this.
 */
@Component
class LabFileLinks {

    static final Duration TTL = Duration.ofMinutes(15);

    private final byte[] key;
    private final String base;
    private final HospitalCalendar calendar;

    LabFileLinks(AppProperties props, HospitalCalendar calendar) {
        this.key = hmac(props.security().jwt().secret().getBytes(StandardCharsets.UTF_8),
                "lab-file-links".getBytes(StandardCharsets.UTF_8));
        this.base = props.api().basePath() + "/lab/files/";
        this.calendar = calendar;
    }

    String url(String fileId) {
        long expires = calendar.now().plus(TTL).getEpochSecond();
        return base + fileId + "?expires=" + expires + "&signature=" + sign(fileId, expires);
    }

    /** True when the signature matches and the link hasn't expired. */
    boolean valid(String fileId, long expires, String signature) {
        if (signature == null || expires < calendar.now().getEpochSecond()) return false;
        return MessageDigest.isEqual(sign(fileId, expires).getBytes(StandardCharsets.US_ASCII),
                signature.getBytes(StandardCharsets.US_ASCII));
    }

    private String sign(String fileId, long expires) {
        byte[] mac = hmac(key, (fileId + ":" + expires).getBytes(StandardCharsets.UTF_8));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac);
    }

    private static byte[] hmac(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is not available", e);
        }
    }
}
