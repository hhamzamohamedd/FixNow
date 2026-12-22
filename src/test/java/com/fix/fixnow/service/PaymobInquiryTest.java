package com.fix.fixnow.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import static org.junit.jupiter.api.Assertions.*;

class PaymobInquiryTest {
    @Test
    void localCheckoutReturnsToOriginalTrustedHost() {
        String lan = "http://192.168.1.3:8080/payment/paymob/callback";
        var service = new PaymobService(RestClient.builder(), new ObjectMapper(), "https://example.org/api",
                "test", "123", "456", lan, "test");
        assertEquals(lan, service.browserReturnUrl("192.168.1.3"));
        assertEquals(lan, service.browserReturnUrl("untrusted.example"));
        assertEquals("http://localhost:8080/payment/paymob/callback", service.browserReturnUrl("localhost"));
        assertEquals("http://127.0.0.1:8080/payment/paymob/callback", service.browserReturnUrl("127.0.0.1"));
    }

    @Test
    void identifiesFailedCheckoutStepWithoutExposingProviderBody() {
        var builder = RestClient.builder().requestInterceptor((request, bytes, execution) -> {
            String path = request.getURI().getPath();
            boolean denied = path.endsWith("/payment_keys");
            String json = denied ? "{\"detail\":\"private provider response\"}"
                    : path.endsWith("/tokens") ? "{\"token\":\"private token\"}" : "{\"id\":123}";
            var response = new org.springframework.mock.http.client.MockClientHttpResponse(
                    json.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    denied ? org.springframework.http.HttpStatus.BAD_REQUEST : org.springframework.http.HttpStatus.OK);
            response.getHeaders().setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
            return response;
        });
        var service = new PaymobService(builder, new ObjectMapper(), "https://example.org/api",
                "test", "123", "456", "http://localhost:8080/payment/paymob/callback", "test");
        var job = new com.fix.fixnow.model.ServiceRequest();
        job.beginBooking(25);
        job.setUser(new com.fix.fixnow.model.User());
        job.setPriceEgp(new java.math.BigDecimal("500.00"));
        var error = assertThrows(PaymobService.CheckoutException.class, () -> service.createPaymentUrl(job, false, "localhost"));
        assertTrue(error.getMessage().contains("payment key creation failed (HTTP 400)"));
        assertFalse(error.getMessage().contains("private"));
        assertNull(job.getPaymobOrderId());
    }

    @Test
    void verifyProviderResponseBeforeCreditingAnOrder() throws Exception {
        var mapper = new ObjectMapper();
        var paymob = new PaymobService(RestClient.builder(), mapper, "https://example.org",
                "test", "123", "", "", "");
        var txn = mapper.readTree("""
                {"order":{"id":77},"integration_id":123,"success":true,"pending":false,
                 "is_voided":false,"is_refunded":false,"is_auth":false,"amount_cents":62500,"currency":"EGP"}
                """);
        assertEquals("62500", paymob.readInquiry("77", txn).amountCents());
        assertNull(paymob.readInquiry("78", txn).amountCents());
        var failed = (com.fasterxml.jackson.databind.node.ObjectNode) txn.deepCopy();
        failed.put("success", false).putObject("data").put("txn_response_code", "DECLINED");
        assertTrue(paymob.readInquiry("77", failed).declined());
        assertFalse(paymob.readInquiry("77", failed.put("pending", true)).declined());
        assertFalse(paymob.readInquiry("78", failed.put("pending", false)).declined());
        for (String flag : java.util.List.of("pending", "is_voided", "is_refunded", "is_auth")) {
            var changed = (com.fasterxml.jackson.databind.node.ObjectNode) txn.deepCopy();
            assertNull(paymob.readInquiry("77", changed.put(flag, true)).amountCents());
        }
    }
}
