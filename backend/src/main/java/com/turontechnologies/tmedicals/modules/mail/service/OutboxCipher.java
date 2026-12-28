package com.turontechnologies.tmedicals.modules.mail.service;

import com.turontechnologies.tmedicals.config.AppProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Encrypts queued email bodies with AES-256-GCM, so someone who can read the database can't take a sign-in link
 * from the outbox. The key is derived from JWT_SECRET, so there is no extra secret to manage. Changing JWT_SECRET
 * makes bodies still waiting unreadable: those emails are given up on, and the person can ask for a new link.
 */
@Component
class OutboxCipher {

    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    OutboxCipher(AppProperties props) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    ("t-medicals outbox v1|" + props.security().jwt().secret()).getBytes(StandardCharsets.UTF_8));
            this.key = new SecretKeySpec(digest, "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    byte[] encrypt(String body) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] sealed = cipher.doFinal(body.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(IV_BYTES + sealed.length).put(iv).put(sealed).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not encrypt an email body", e);
        }
    }

    /** @throws GeneralSecurityException if it was encrypted with another key or has been changed */
    String decrypt(byte[] stored) throws GeneralSecurityException {
        if (stored == null || stored.length <= IV_BYTES) throw new GeneralSecurityException("No body");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, stored, 0, IV_BYTES));
        return new String(cipher.doFinal(stored, IV_BYTES, stored.length - IV_BYTES), StandardCharsets.UTF_8);
    }
}
