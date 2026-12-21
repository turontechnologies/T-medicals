package com.turontechnologies.tmedicals;

import com.turontechnologies.tmedicals.modules.billing.paystack.PaystackClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Shared setup for the HTTP tests. Every test class extends this, so they all run in one Spring
 * context on one in-memory database. Mail and Paystack are replaced with mocks.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class ApiTestBase {

    @MockitoBean protected JavaMailSender mailSender;
    @MockitoBean protected PaystackClient paystack;
}
