package com.fix.fixnow.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fix.fixnow.model.ServiceRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Service
public class PaymobService {
    private static final Logger log = LoggerFactory.getLogger(PaymobService.class);
    private final RestClient client;
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String integrationId;
    private final String iframeId;
    private final String callbackUrl;
    private final String hmacSecret;

    public PaymobService(
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper,
            @Value("${fixnow.paymob.api-url:https://accept.paymob.com/api}") String apiUrl,
            @Value("${fixnow.paymob.api-key:}") String apiKey,
            @Value("${fixnow.paymob.integration-id:}") String integrationId,
            @Value("${fixnow.paymob.iframe-id:}") String iframeId,
            @Value("${fixnow.paymob.callback-url:http://localhost:8080/payment/paymob/callback}") String callbackUrl,
            @Value("${fixnow.paymob.hmac-secret:}") String hmacSecret
    ) {
        this.client = restClientBuilder.baseUrl(apiUrl).build();
        this.objectMapper = objectMapper;
        this.apiKey = apiKey;
        this.integrationId = integrationId;
        this.iframeId = iframeId;
        this.callbackUrl = callbackUrl;
        this.hmacSecret = hmacSecret;
    }

    public boolean isValidCallback(Map<String, String> params) {
        if (hmacSecret.isBlank() || params.get("hmac") == null) return false;
        List<String> fields = List.of("amount_cents", "created_at", "currency", "error_occured", "has_parent_transaction", "id", "integration_id", "is_3d_secure", "is_auth", "is_capture", "is_refunded", "is_standalone_payment", "is_voided", "order", "owner", "pending", "source_data.pan", "source_data.sub_type", "source_data.type", "success");
        StringBuilder message = new StringBuilder();
        for (String field : fields) message.append(params.getOrDefault(field, ""));
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(hmacSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            String expected = java.util.HexFormat.of().formatHex(mac.doFinal(message.toString().getBytes(StandardCharsets.UTF_8)));
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), params.get("hmac").getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            return false;
        }
    }

    public String createPaymentUrl(ServiceRequest request) {
        if (apiKey.isBlank() || integrationId.isBlank() || iframeId.isBlank()) {
            throw new IllegalStateException("Paymob is not configured. Set PAYMOB_API_KEY, PAYMOB_INTEGRATION_ID and PAYMOB_IFRAME_ID.");
        }
        if (callbackUrl.contains("localhost") || callbackUrl.contains("127.0.0.1")) {
            log.warn("Paymob callback URL is local ({}); payment may complete but Paymob cannot reach the callback from the internet.", callbackUrl);
        }

        String authToken = text(post("/auth/tokens", Map.of("api_key", apiKey)), "token");
        long amountCents = request.getPriceEgp().movePointRight(2).longValueExact();

        Map<String, Object> orderBody = new HashMap<>();
        orderBody.put("auth_token", authToken);
        orderBody.put("delivery_needed", false);
        orderBody.put("amount_cents", amountCents);
        orderBody.put("currency", "EGP");
        // Paymob rejects a second order when merchant_order_id is reused. A
        // checkout can be retried after a failed payment-key request, so every
        // attempt needs its own merchant order reference.
        orderBody.put("merchant_order_id", "FIXNOW-" + request.getId() + "-" + System.currentTimeMillis());
        JsonNode order = post("/ecommerce/orders", orderBody);

        Map<String, Object> billing = new HashMap<>();
        billing.put("first_name", safe(request.getUser().getName()));
        billing.put("last_name", "Customer");
        billing.put("email", safe(request.getUser().getEmail()));
        billing.put("phone_number", safe(request.getUser().getPhone()));
        billing.put("street", safe(request.getLocation()));
        billing.put("building", "NA"); billing.put("floor", "NA"); billing.put("apartment", "NA");
        billing.put("shipping_method", "NA"); billing.put("postal_code", "NA");
        billing.put("city", "Cairo"); billing.put("country", "EG"); billing.put("state", "Cairo");
        Map<String, Object> keyBody = new HashMap<>();
        keyBody.put("auth_token", authToken);
        keyBody.put("amount_cents", amountCents);
        keyBody.put("expiration", 3600);
        keyBody.put("order_id", order.get("id").asLong());
        keyBody.put("billing_data", billing);
        keyBody.put("currency", "EGP");
        keyBody.put("integration_id", Long.parseLong(integrationId));
        keyBody.put("lock_order_when_paid", true);
        keyBody.put("redirection_url", callbackUrl);
        String paymentToken = text(post("/acceptance/payment_keys", keyBody), "token");
        request.setPaymobOrderId(String.valueOf(order.get("id").asLong()));
        request.setPaymentStatus("PENDING");
        return "https://accept.paymob.com/api/acceptance/iframes/" + iframeId + "?payment_token=" + paymentToken;
    }

    private JsonNode post(String path, Object body) {
        try {
            return client.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException ex) {
            String responseBody = ex.getResponseBodyAsString();
            log.error("Paymob API {} failed with HTTP {}: {}", path, ex.getStatusCode().value(), responseBody);
            throw new IllegalStateException("Paymob API request failed at " + path + " (HTTP " + ex.getStatusCode().value() + ")", ex);
        }
    }

    private String text(JsonNode node, String field) {
        if (node == null || node.get(field) == null || node.get(field).asText().isBlank()) {
            throw new IllegalStateException("Paymob returned an invalid response.");
        }
        return node.get(field).asText();
    }

    private String safe(String value) { return value == null || value.isBlank() ? "NA" : value; }
}
