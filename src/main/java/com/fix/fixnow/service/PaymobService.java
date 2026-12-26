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
        var factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(8000);
        factory.setReadTimeout(15000);
        this.client = restClientBuilder.baseUrl(apiUrl).requestFactory(factory).build();
        this.objectMapper = objectMapper;
        this.apiKey = apiKey;
        this.integrationId = integrationId;
        this.iframeId = iframeId;
        this.callbackUrl = callbackUrl;
        this.hmacSecret = hmacSecret;
    }

    @Value("${PAYMOB_SECRET_KEY:}")
    private String secretKey = "";
    @Value("${PAYMOB_PUBLIC_KEY:}")
    private String publicKey = "";

    public boolean supportsCards() {
        return !secretKey.isBlank() && !publicKey.isBlank();
    }

    public boolean validToken(JsonNode obj, String signature) {
        StringBuilder data = new StringBuilder();
        for (String key : List.of("card_subtype", "created_at", "email", "id", "masked_pan", "merchant_id", "order_id", "token"))
            data.append(obj.path(key).asText(""));
        return supportsCards() && !obj.path("token").asText("").isBlank() && signed(data, signature);
    }

    public boolean isValidCallback(Map<String, String> params) {
        if (hmacSecret.isBlank() || params.get("hmac") == null) return false;
        List<String> fields = List.of("amount_cents", "created_at", "currency", "error_occured", "has_parent_transaction", "id", "integration_id", "is_3d_secure", "is_auth", "is_capture", "is_refunded", "is_standalone_payment", "is_voided", "order", "owner", "pending", "source_data.pan", "source_data.sub_type", "source_data.type", "success");
        StringBuilder message = new StringBuilder();
        for (String field : fields) message.append(params.getOrDefault(field, ""));
        return integrationId.equals(params.get("integration_id")) && signed(message, params.get("hmac"));
    }

    private boolean signed(StringBuilder message, String signature) {
        if (hmacSecret.isBlank() || signature == null) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(hmacSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            String expected = java.util.HexFormat.of().formatHex(mac.doFinal(message.toString().getBytes(StandardCharsets.UTF_8)));
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            return false;
        }
    }

    public record Inquiry(String amountCents, String message, boolean declined) {
        public Inquiry(String amountCents, String message) {
            this(amountCents, message, false);
        }
    }

    public Inquiry inquire(String order) {
        if (apiKey.isBlank() || integrationId.isBlank())
            return new Inquiry(null, "Payment lookup is unavailable. Ask the admin to check the order in Paymob.");
        String auth = text(post("/auth/tokens", Map.of("api_key", apiKey)), "token");
        JsonNode txn = client.post().uri("/ecommerce/orders/transaction_inquiry")
                .header("Authorization", "Bearer " + auth)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("auth_token", auth, "order_id", order))
                .retrieve().body(JsonNode.class);
        return readInquiry(order, txn);
    }

    Inquiry readInquiry(String order, JsonNode txn) {
        Inquiry unverified = new Inquiry(null, "Payment could not be verified. Check this order in Paymob before paying again.");
        if (txn == null || !order.equals(txn.path("order").path("id").asText())
                || !integrationId.equals(txn.path("integration_id").asText())
                || !"EGP".equals(txn.path("currency").asText())) return unverified;
        if (txn.path("pending").asBoolean(true))
            return new Inquiry(null, "Paymob is still processing this payment. Wait and check again without paying twice.");
        if (txn.path("is_refunded").asBoolean(true) || txn.path("is_voided").asBoolean(true)
                || txn.path("refunded_amount_cents").asLong(0) != 0 || txn.path("is_auth").asBoolean(true)
                || !txn.path("success").isBoolean() || !txn.path("amount_cents").isIntegralNumber())
            return unverified;
        if (!txn.path("success").booleanValue()) {
            JsonNode data = txn.path("data");
            String code = data.path("txn_response_code").asText("");
            String authentication = data.path("migs_transaction").path("authenticationStatus").asText("");
            if ("DECLINED".equals(code) || "AUTHENTICATION_FAILED".equals(code)) {
                String reason = "AUTHENTICATION_FAILED".equals(authentication) || "AUTHENTICATION_FAILED".equals(code)
                        ? "Card authentication failed." : "Paymob declined the payment.";
                return new Inquiry(txn.path("amount_cents").asText(), reason, true);
            }
            String detail = switch (code) {
                case "TIMED_OUT", "TIMEOUT" -> "Paymob reported a timeout.";
                case "ERROR" -> "Paymob reported a processing error.";
                default -> "Paymob did not confirm a successful transaction.";
            };
            return new Inquiry(null, detail + " Verify the order in Paymob before trying again.");
        }
        return new Inquiry(txn.path("amount_cents").asText(), null);
    }

    String browserReturnUrl(String host) {
        // The default callback URL is localhost, which means the phone itself when
        // checkout is started from a phone. For local development, use the same
        // loopback/LAN address the browser used, but never copy an arbitrary public
        // Host header into a payment redirect.
        var configured = java.net.URI.create(callbackUrl);
        if ("http".equalsIgnoreCase(configured.getScheme())
                && ("localhost".equalsIgnoreCase(configured.getHost())
                    || "127.0.0.1".equals(configured.getHost()))
                && isLocalBrowserHost(host)) {
            return org.springframework.web.util.UriComponentsBuilder.fromUri(configured)
                    .host(host).build(true).toUriString();
        }
        return callbackUrl;
    }

    private boolean isLocalBrowserHost(String host) {
        if (host == null) return false;
        if ("localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host)) return true;

        String[] octets = host.split("\\.", -1);
        if (octets.length != 4) return false;
        int[] address = new int[4];
        try {
            for (int i = 0; i < octets.length; i++) {
                if (octets[i].isEmpty() || octets[i].length() > 3) return false;
                address[i] = Integer.parseInt(octets[i]);
                if (address[i] < 0 || address[i] > 255) return false;
            }
        } catch (NumberFormatException ex) {
            return false;
        }

        return address[0] == 10
                || (address[0] == 172 && address[1] >= 16 && address[1] <= 31)
                || (address[0] == 192 && address[1] == 168);
    }

    public String createPaymentUrl(ServiceRequest request, boolean useCard, String browserHost) {
        if (hmacSecret.isBlank() || integrationId.isBlank() || (!supportsCards() && (apiKey.isBlank() || iframeId.isBlank()))) {
            throw new CheckoutException("Paymob configuration is incomplete. Contact the FixNow admin.", null);
        }
        if (callbackUrl.contains("localhost") || callbackUrl.contains("127.0.0.1")) {
            log.warn("Paymob callback URL is local ({}); payment may complete but Paymob cannot reach the callback from the internet.", callbackUrl);
        }

        long amountCents = request.getDue().movePointRight(2).longValueExact();
        if (supportsCards()) {
            var user = request.getUser();
            Map<String, Object> body = new HashMap<>();
            body.put("amount", amountCents);
            body.put("currency", "EGP");
            body.put("payment_methods", List.of(Long.valueOf(integrationId)));
            body.put("billing_data", Map.of("first_name", safe(user.getName()), "last_name", "Customer",
                    "phone_number", safe(user.getPhone()), "email", safe(user.getEmail()),
                    "country", "EG", "city", "Cairo", "street", safe(request.getLocation()),
                    "building", "NA", "floor", "NA", "apartment", "NA"));
            body.put("redirection_url", browserReturnUrl(browserHost));
            body.put("notification_url", callbackUrl);
            body.put("expiration", 3600);
            if (useCard && user.getCardToken() != null) body.put("card_tokens", List.of(user.getCardToken()));
            JsonNode result = post("https://accept.paymob.com/v1/intention/", body);
            String url = org.springframework.web.util.UriComponentsBuilder
                    .fromUriString("https://accept.paymob.com/unifiedcheckout/")
                    .queryParam("publicKey", publicKey).queryParam("clientSecret", text(result, "client_secret"))
                    .build().encode().toUriString();
            request.setPaymobOrderId(text(result, "intention_order_id"));
            return url;
        }
        String authToken = text(post("/auth/tokens", Map.of("api_key", apiKey)), "token");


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
        keyBody.put("order_id", Long.parseLong(text(order, "id")));
        keyBody.put("billing_data", billing);
        keyBody.put("currency", "EGP");
        keyBody.put("integration_id", Long.parseLong(integrationId));
        keyBody.put("lock_order_when_paid", true);
        keyBody.put("redirection_url", browserReturnUrl(browserHost));
        String paymentToken = text(post("/acceptance/payment_keys", keyBody), "token");
        request.setPaymobOrderId(String.valueOf(Long.parseLong(text(order, "id"))));

        return "https://accept.paymob.com/api/acceptance/iframes/" + iframeId + "?payment_token=" + paymentToken;
    }

    public static final class CheckoutException extends RuntimeException {
        private CheckoutException(String message, Throwable cause) { super(message, cause); }
    }

    private JsonNode post(String path, Object body) {
        String stage = switch (path) {
            case "/auth/tokens" -> "authentication";
            case "/ecommerce/orders" -> "order creation";
            case "/acceptance/payment_keys" -> "payment key creation";
            default -> "checkout creation";
        };
        try {
            var request = client.post().uri(path).contentType(MediaType.APPLICATION_JSON);
            if ("https://accept.paymob.com/v1/intention/".equals(path)) {
                request.header("Authorization", "Token " + secretKey);
            }
            JsonNode response = request.body(objectMapper.writeValueAsBytes(body)).retrieve().body(JsonNode.class);
            if (response == null) throw new CheckoutException("Paymob returned no response during " + stage + ".", null);
            return response;
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            String advice = switch (status) {
                case 401, 403 -> "Ask the admin to check the Paymob credentials and integration.";
                case 429 -> "Wait a minute before trying again.";
                case 400, 422 -> "Ask the admin to check the order and billing details.";
                default -> "Try again later.";
            };
            throw new CheckoutException("Paymob " + stage + " failed (HTTP " + status + "). " + advice, ex);
        } catch (org.springframework.web.client.ResourceAccessException ex) {
            String issue = ex.getMostSpecificCause() instanceof java.net.SocketTimeoutException
                    ? "timed out" : "could not connect";
            throw new CheckoutException("FixNow " + issue + " during Paymob " + stage + ". Check the connection and retry.", ex);
        } catch (com.fasterxml.jackson.core.JsonProcessingException | org.springframework.web.client.RestClientException ex) {
            throw new CheckoutException("Invalid data during Paymob " + stage + ". Contact the FixNow admin.", ex);
        }
    }

    private String text(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field) || node.get(field).asText().isBlank()) {
            throw new CheckoutException("Paymob returned an incomplete checkout response.", null);
        }
        return node.get(field).asText();
    }

    private String safe(String value) { return value == null || value.isBlank() ? "NA" : value; }
}
