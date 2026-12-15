package com.fix.fixnow;

import com.fix.fixnow.model.Role;
import com.fix.fixnow.model.ServiceRequest;
import com.fix.fixnow.model.Technician;
import com.fix.fixnow.model.User;
import com.fix.fixnow.repository.MessageRepo;
import com.fix.fixnow.repository.ReviewRepo;
import com.fix.fixnow.repository.ServiceRequestRepo;
import com.fix.fixnow.repository.TechnicianRepo;
import com.fix.fixnow.repository.UserRepo;
import com.fix.fixnow.security.SessionAuthConstants;
import com.fix.fixnow.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "fixnow.payment.mode=paymob")
@AutoConfigureMockMvc
class FixnowApplicationTests {

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    private com.fix.fixnow.service.PaymobService paymob;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepo userRepo;

    @Autowired
    private TechnicianRepo technicianRepo;

    @Autowired
    private ServiceRequestRepo serviceRequestRepo;

    @Autowired
    private ReviewRepo reviewRepo;

    @Autowired
    private MessageRepo messageRepo;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private com.fix.fixnow.repository.ModerationRepo moderationRepo;

    @BeforeEach
    void cleanDatabase() {
        moderationRepo.deleteAll();
        messageRepo.deleteAll();
        reviewRepo.deleteAll();
        serviceRequestRepo.deleteAll();
        technicianRepo.deleteAll();
        userRepo.deleteAll();
    }

    @Test
    void contextLoads() {
    }

    @Test
    void earningsPreviewUsesDateFiltersWithoutChangingActuals() throws Exception {
        var admin = sessionFor(createUser("Finance", "preview@example.com", Role.ADMIN));
        String day = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Cairo"))
                .minusYears(1).withDayOfYear(1).toString();
        mockMvc.perform(get("/admin/dashboard").session(admin).param("preview","true")
                        .param("from",day).param("to",day))
                .andExpect(status().isOk())
                .andExpect(model().attribute("paidTransactions",10L))
                .andExpect(model().attribute("paidRevenue",new java.math.BigDecimal("2700.00")))
                .andExpect(model().attribute("earned",new java.math.BigDecimal("675.00")))
                .andExpect(model().attribute("technicianNet",new java.math.BigDecimal("2025.00")))
                .andExpect(model().attribute("held",new java.math.BigDecimal("775.00")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Return to actuals")));
        assertEquals(0,serviceRequestRepo.count());
        mockMvc.perform(get("/admin/dashboard").session(admin))
                .andExpect(model().attribute("earned",java.math.BigDecimal.ZERO))
                .andExpect(model().attribute("held",java.math.BigDecimal.ZERO));
    }

    @Test
    void dashboardCountsAvailableRegisteredTechnicians() throws Exception {
        User customer = createUser("Customer", "count.customer@example.com", Role.CUSTOMER);
        mockMvc.perform(get("/customer/dashboard").session(sessionFor(customer)))
                .andExpect(model().attribute("nearbyTechniciansCount", 0L));

        User realTechnician = createUser("Technician", "real.technician@example.com", Role.TECHNICIAN);
        mockMvc.perform(get("/customer/dashboard").session(sessionFor(customer)))
                .andExpect(model().attribute("nearbyTechniciansCount", 1L));

        Technician profile = technicianRepo.findByUser_Id(realTechnician.getId()).orElseThrow();
        profile.setAvailable(false);
        technicianRepo.save(profile);
        mockMvc.perform(get("/customer/dashboard").session(sessionFor(customer)))
                .andExpect(model().attribute("nearbyTechniciansCount", 0L));
    }

    @Test
    void customerAssistantIsCustomerOnlyAndReportsMissingGeminiConfiguration() throws Exception {
        mockMvc.perform(post("/api/customer/assistant/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"What is my request status?\"}"))
                .andExpect(status().isUnauthorized());

        User technician = createUser("Assistant Technician", "assistant.tech@example.com", Role.TECHNICIAN);
        mockMvc.perform(post("/api/customer/assistant/chat")
                        .session(sessionFor(technician))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"What is my request status?\"}"))
                .andExpect(status().isForbidden());

        User customer = createUser("Assistant Customer", "assistant.customer@example.com", Role.CUSTOMER);
        mockMvc.perform(get("/customer/dashboard").session(sessionFor(customer)))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("FixNow AI assistant")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/api/customer/assistant/chat")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("aria-expanded=\"false\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"assistant-panel\" aria-labelledby=\"assistant-title\" hidden")));

        mockMvc.perform(post("/api/customer/assistant/chat")
                        .session(sessionFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"What is my request status?\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("The AI assistant is not configured. Set GEMINI_API_KEY on the server."));
    }

    @Test
    void registerHashesPasswordAndLoginAcceptsRawPassword() {
        User saved = createUser("Secure User", "secure.user@example.com", Role.CUSTOMER);

        assertNotEquals("plain123", saved.getPassword());
        assertTrue(saved.getPassword().startsWith("$2"));
        assertTrue(authService.login("secure.user@example.com", "plain123").isPresent());
        assertTrue(authService.login("secure.user@example.com", "wrong-password").isEmpty());
    }

    @Test
    void publicRegistrationRedirectsToLoginAndRejectsAdmin() throws Exception {
        mockMvc.perform(post("/register")
                        .param("name", "Public Customer")
                        .param("email", "public.customer@example.com")
                        .param("phone", "+201000000010")
                        .param("password", "plain123")
                        .param("role", "CUSTOMER"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?success=registered"));

        assertTrue(userRepo.findByEmail("public.customer@example.com").isPresent());

        mockMvc.perform(post("/register")
                        .param("name", "Public Admin")
                        .param("email", "public.admin@example.com")
                        .param("phone", "+201000000011")
                        .param("password", "plain123")
                        .param("role", "ADMIN"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/register?error=role_not_allowed"));

        assertTrue(userRepo.findByEmail("public.admin@example.com").isEmpty());
    }

    @Test
    void registerPageUsesRoleFirstCustomerAndTechnicianForms() throws Exception {
        mockMvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Customer account")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Technician account")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("What is your profession?")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Short work description")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("value=\"ADMIN\""))));
    }

    @Test
    void technicianRegistrationCreatesTechnicianProfile() throws Exception {
        mockMvc.perform(post("/register")
                        .param("name", "New Technician")
                        .param("email", "new.tech@example.com")
                        .param("phone", "+201000000012")
                        .param("password", "plain123")
                        .param("role", "TECHNICIAN")
                        .param("skill", "AC Repair")
                        .param("description", "I repair split AC units and cooling problems."))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?success=registered"));

        User techUser = userRepo.findByEmail("new.tech@example.com").orElseThrow();
        Technician technician = technicianRepo.findByUser_Id(techUser.getId()).orElseThrow();

        assertEquals("New Technician", technician.getName());
        assertEquals("AC Repair", technician.getSkill());
        assertEquals("I repair split AC units and cooling problems.", technician.getDescription());
        assertTrue(technician.isAvailable());
    }

    @Test
    void protectedPagesRedirectAndApiReturnsJsonAuthErrors() throws Exception {
        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        mockMvc.perform(get("/api/chat/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401));

        User admin = createUser("Admin User", "admin@example.com", Role.ADMIN);
        User customer = createUser("Customer User", "customer@example.com", Role.CUSTOMER);

        mockMvc.perform(get("/admin/dashboard").session(sessionFor(admin)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/admin/dashboard").session(sessionFor(customer)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/access-denied"));
    }

    @Test
    void dashboardPagesRenderForEachRole() throws Exception {
        User admin = createUser("Admin User", "admin.dashboard@example.com", Role.ADMIN);
        User customer = createUser("Customer User", "customer.dashboard@example.com", Role.CUSTOMER);
        User technicianUser = createUser("Technician User", "tech.dashboard@example.com", Role.TECHNICIAN);

        mockMvc.perform(get("/admin/dashboard").session(sessionFor(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/customer/dashboard").session(sessionFor(customer)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/technician/dashboard").session(sessionFor(technicianUser)))
                .andExpect(status().isOk());
    }

    @Test
    void customerCanCreateAndViewRequest() throws Exception {
        User customer = createUser("Request Customer", "request.customer@example.com", Role.CUSTOMER);
        MockHttpSession customerSession = sessionFor(customer);

        mockMvc.perform(post("/customer/request/new")
                        .session(customerSession)
                        .param("category", "PLUMBING")
                        .param("location", "Cairo")
                        .param("urgency", "URGENT")
                        .param("description", "Kitchen sink leak"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/customer/request/*/payment"));

        List<ServiceRequest> requests = serviceRequestRepo.findByUser_Id(customer.getId());
        assertEquals(1, requests.size());
        assertEquals(ServiceRequest.DEPOSIT_DUE, requests.get(0).getStatus());
        mockMvc.perform(get("/customer/request/{id}/payment", requests.get(0).getId()).session(customerSession))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("50% deposit")));

        mockMvc.perform(get("/customer/request/{id}", requests.get(0).getId()).session(customerSession))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Deposit required")));
    }

    @Test
    void customerRequestAutoMatchesAvailableTechnicianBySkill() throws Exception {
        User customer = createUser("Auto Match Customer", "auto.match.customer@example.com", Role.CUSTOMER);
        User plumberUser = createUser("Auto Match Plumber", "auto.match.plumber@example.com", Role.TECHNICIAN);
        Technician plumber = technicianRepo.findByUser_Id(plumberUser.getId()).orElseThrow();
        plumber.setSkill("Plumbing");
        technicianRepo.save(plumber);

        mockMvc.perform(post("/customer/request/new")
                        .session(sessionFor(customer))
                        .param("category", "PLUMBING")
                        .param("location", "Cairo")
                        .param("urgency", "URGENT")
                        .param("description", "Kitchen sink leak"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/customer/request/*/payment"));

        ServiceRequest request = serviceRequestRepo.findByUser_Id(customer.getId()).get(0);
        assertNull(request.getTechnician());
        request.setPaymobOrderId("100");
        serviceRequestRepo.save(request);
        org.mockito.Mockito.when(paymob.isValidCallback(org.mockito.ArgumentMatchers.anyMap())).thenReturn(true);
        callback("100", "1");
        assertEquals(ServiceRequest.DEPOSIT_DUE, serviceRequestRepo.findById(request.getId()).orElseThrow().getStatus());
        callback("100", "31250");
        request = serviceRequestRepo.findById(request.getId()).orElseThrow();
        assertEquals(ServiceRequest.ASSIGNED, request.getStatus());
        assertEquals(plumber.getId(), request.getTechnician().getId());
        assertFalse(technicianRepo.findById(plumber.getId()).orElseThrow().isAvailable());
        assertFalse(request.isPayable());
        assertTrue(request.isPaymentHeld());
        assertEquals(0, request.getTransferDue().signum());
        User admin = createUser("Finance", "finance@example.com", Role.ADMIN);
        mockMvc.perform(post("/technician/request/{id}/accept", request.getId()).session(sessionFor(plumberUser)))
                .andExpect(redirectedUrl("/technician/dashboard?success=request_accepted"));
        callback("100", "31250");
        mockMvc.perform(post("/admin/request/{id}/transfer", request.getId()).session(sessionFor(admin))
                        .param("amount", "468.75").param("reference", "EARLY").param("finalPayment", "true"))
                .andExpect(flash().attribute("transferMessage", org.hamcrest.Matchers.containsString("not recorded")));
        mockMvc.perform(get("/admin/dashboard").session(sessionFor(admin)))
                .andExpect(model().attribute("held", new java.math.BigDecimal("312.50")))
                .andExpect(model().attribute("earned", java.math.BigDecimal.ZERO));
        mockMvc.perform(get("/technician/dashboard").session(sessionFor(plumberUser)))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Deposit held")));
        mockMvc.perform(post("/technician/request/{id}/complete", request.getId()).session(sessionFor(plumberUser)))
                .andExpect(redirectedUrl("/technician/dashboard?success=request_completed"));
        request = serviceRequestRepo.findById(request.getId()).orElseThrow();
        assertTrue(request.isPayable());
        assertEquals(0, request.getTransferDue().signum());
        request.setPaymobOrderId("101");
        serviceRequestRepo.save(request);
        callback("101", "31250");
        mockMvc.perform(get("/customer/dashboard").session(sessionFor(customer))).andExpect(status().isOk());
        request = serviceRequestRepo.findById(request.getId()).orElseThrow();
        assertFalse(request.isPaymentHeld());
        assertFalse(request.isPayable());
        assertEquals("468.75", request.getTransferDue().toString());
        assertEquals("PAID", request.getPaymentStatus());
        assertEquals("156.25", request.getCommission().toString());
        assertEquals("468.75", request.getTechnicianNet().toString());
        mockMvc.perform(get("/admin/dashboard").session(sessionFor(admin)))
                .andExpect(status().isOk()).andExpect(model().attribute("earned", new java.math.BigDecimal("156.25")))
                .andExpect(model().attribute("paidRevenue", new java.math.BigDecimal("625.00")));
        mockMvc.perform(get("/admin/dashboard").session(sessionFor(admin))
                        .param("from", "2020-03-01").param("to", "2020-03-31"))
                .andExpect(model().attribute("earned", java.math.BigDecimal.ZERO));
        mockMvc.perform(post("/admin/request/{id}/transfer", request.getId()).session(sessionFor(admin))
                        .param("amount", "468.75").param("reference", "ABC123").param("finalPayment", "true"))
                .andExpect(status().is3xxRedirection());
        assertEquals(0, serviceRequestRepo.findById(request.getId()).orElseThrow().getTransferDue().signum());
    }

    @Test
    void savedCardNeedsConsentAndSignedOrder() throws Exception {
        User customer = createUser("Card Customer", "card@example.com", Role.CUSTOMER);
        ServiceRequest job = createRequest(customer, null, ServiceRequest.PENDING);
        job.beginBooking(25);
        job.setPriceEgp(new java.math.BigDecimal("500.00"));
        serviceRequestRepo.save(job);
        org.mockito.Mockito.when(paymob.supportsCards()).thenReturn(true);
        org.mockito.Mockito.when(paymob.createPaymentUrl(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(false)))
                .thenAnswer(call -> {
                    ServiceRequest booking = call.getArgument(0);
                    booking.setPaymobOrderId("555");
                    return "https://example.com/checkout";
                });
        mockMvc.perform(post("/customer/request/{id}/payment", job.getId()).session(sessionFor(customer))
                        .param("saveCard", "true")).andExpect(redirectedUrl("https://example.com/checkout"));
        String body = """
                {"type":"TOKEN","obj":{"order_id":"555","token":"test-token"}}
                """;
        mockMvc.perform(post("/payment/paymob/callback").param("hmac", "invalid")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        assertNull(userRepo.findById(customer.getId()).orElseThrow().getCardToken());
        org.mockito.Mockito.when(paymob.validToken(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("valid"))).thenReturn(true);
        mockMvc.perform(post("/payment/paymob/callback").param("hmac", "valid")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        assertEquals("test-token", userRepo.findById(customer.getId()).orElseThrow().getCardToken());
    }

    private void callback(String order, String cents) throws Exception {
        mockMvc.perform(get("/payment/paymob/callback").param("order", order).param("amount_cents", cents)
                .param("success", "true").param("currency", "EGP").param("pending", "false")
                .param("is_voided", "false").param("is_refunded", "false"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void technicianAcceptsAndCompletesOnlyWhenAvailable() throws Exception {
        User customer = createUser("Tech Flow Customer", "tech.flow.customer@example.com", Role.CUSTOMER);
        User technicianUser = createUser("Tech Flow Worker", "tech.flow.worker@example.com", Role.TECHNICIAN);
        Technician technician = technicianRepo.findByUser_Id(technicianUser.getId()).orElseThrow();
        technician.setSkill("Plumbing");
        technicianRepo.save(technician);
        ServiceRequest firstRequest = createRequest(customer, null, ServiceRequest.PENDING);
        ServiceRequest secondRequest = createRequest(customer, null, ServiceRequest.PENDING);

        mockMvc.perform(post("/technician/request/{id}/accept", firstRequest.getId()).session(sessionFor(technicianUser)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/technician/dashboard?success=request_accepted"));

        ServiceRequest accepted = serviceRequestRepo.findById(firstRequest.getId()).orElseThrow();
        assertEquals(ServiceRequest.ACCEPTED, accepted.getStatus());
        assertEquals(technician.getId(), accepted.getTechnician().getId());
        assertFalse(technicianRepo.findById(technician.getId()).orElseThrow().isAvailable());

        mockMvc.perform(post("/technician/request/{id}/accept", secondRequest.getId()).session(sessionFor(technicianUser)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/technician/dashboard?error=accept_failed"));

        mockMvc.perform(post("/technician/request/{id}/complete", firstRequest.getId()).session(sessionFor(technicianUser)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/technician/dashboard?success=request_completed"));

        ServiceRequest completed = serviceRequestRepo.findById(firstRequest.getId()).orElseThrow();
        assertEquals(ServiceRequest.COMPLETED, completed.getStatus());
        assertTrue(technicianRepo.findById(technician.getId()).orElseThrow().isAvailable());
    }

    @Test
    void adminAssignsOnlyAvailableTechnicians() throws Exception {
        User admin = createUser("Dispatch Admin", "dispatch.admin@example.com", Role.ADMIN);
        User customer = createUser("Dispatch Customer", "dispatch.customer@example.com", Role.CUSTOMER);
        User technicianUser = createUser("Dispatch Technician", "dispatch.tech@example.com", Role.TECHNICIAN);
        Technician technician = technicianRepo.findByUser_Id(technicianUser.getId()).orElseThrow();
        technician.setSkill("Plumbing");
        technicianRepo.save(technician);
        ServiceRequest request = createRequest(customer, null, ServiceRequest.PENDING);

        technician.setAvailable(false);
        technicianRepo.save(technician);

        mockMvc.perform(post("/admin/request/{requestId}/assign/{technicianId}", request.getId(), technician.getId()).session(sessionFor(admin)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/dashboard?error=assign_failed"));

        assertNull(serviceRequestRepo.findById(request.getId()).orElseThrow().getTechnician());

        technician.setAvailable(true);
        technicianRepo.save(technician);

        mockMvc.perform(post("/admin/request/{requestId}/assign/{technicianId}", request.getId(), technician.getId()).session(sessionFor(admin)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/dashboard?success=technician_assigned"));

        ServiceRequest assigned = serviceRequestRepo.findById(request.getId()).orElseThrow();
        assertEquals(ServiceRequest.ASSIGNED, assigned.getStatus());
        assertEquals(technician.getId(), assigned.getTechnician().getId());
        assertFalse(technicianRepo.findById(technician.getId()).orElseThrow().isAvailable());
    }

    @Test
    void adminAndTechnicianCannotBypassSkillMatching() throws Exception {
        User admin = createUser("Mismatch Admin", "mismatch.admin@example.com", Role.ADMIN);
        User customer = createUser("Mismatch Customer", "mismatch.customer@example.com", Role.CUSTOMER);
        User technicianUser = createUser("Mismatch Electrician", "mismatch.tech@example.com", Role.TECHNICIAN);
        Technician technician = technicianRepo.findByUser_Id(technicianUser.getId()).orElseThrow();
        technician.setSkill("Electricity");
        technicianRepo.save(technician);
        ServiceRequest request = createRequest(customer, null, ServiceRequest.PENDING);

        mockMvc.perform(post("/admin/request/{requestId}/assign/{technicianId}", request.getId(), technician.getId()).session(sessionFor(admin)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/dashboard?error=assign_failed"));

        mockMvc.perform(post("/technician/request/{id}/accept", request.getId()).session(sessionFor(technicianUser)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/technician/dashboard?error=accept_failed"));

        ServiceRequest unchanged = serviceRequestRepo.findById(request.getId()).orElseThrow();
        assertEquals(ServiceRequest.PENDING, unchanged.getStatus());
        assertNull(unchanged.getTechnician());
    }

    @Test
    void technicianAvailabilityToggleIsBlockedByActiveJobs() throws Exception {
        User customer = createUser("Availability Customer", "availability.customer@example.com", Role.CUSTOMER);
        User technicianUser = createUser("Availability Tech", "availability.tech@example.com", Role.TECHNICIAN);
        Technician technician = technicianRepo.findByUser_Id(technicianUser.getId()).orElseThrow();
        technician.setSkill("Plumbing");
        technician.setAvailable(false);
        technicianRepo.save(technician);

        mockMvc.perform(post("/technician/availability")
                        .session(sessionFor(technicianUser))
                        .param("available", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/technician/dashboard?success=availability_updated"));

        assertTrue(technicianRepo.findById(technician.getId()).orElseThrow().isAvailable());

        ServiceRequest assigned = createRequest(customer, technicianRepo.findById(technician.getId()).orElseThrow(), ServiceRequest.ASSIGNED);
        technician = technicianRepo.findById(technician.getId()).orElseThrow();
        technician.setAvailable(false);
        technicianRepo.save(technician);

        mockMvc.perform(post("/technician/availability")
                        .session(sessionFor(technicianUser))
                        .param("available", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/technician/dashboard?error=availability_failed"));

        assertFalse(technicianRepo.findById(technician.getId()).orElseThrow().isAvailable());

        mockMvc.perform(post("/technician/request/{id}/accept", assigned.getId()).session(sessionFor(technicianUser)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/technician/dashboard?success=request_accepted"));

        mockMvc.perform(post("/technician/request/{id}/complete", assigned.getId()).session(sessionFor(technicianUser)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/technician/dashboard?success=request_completed"));

        assertTrue(technicianRepo.findById(technician.getId()).orElseThrow().isAvailable());
    }

    @Test
    void reviewRequiresCompletedRequestAndIsOnePerRequest() throws Exception {
        User customer = createUser("Review Customer", "review.customer@example.com", Role.CUSTOMER);
        User technicianUser = createUser("Review Technician", "review.tech@example.com", Role.TECHNICIAN);
        Technician technician = technicianRepo.findByUser_Id(technicianUser.getId()).orElseThrow();
        ServiceRequest request = createRequest(customer, technician, ServiceRequest.ACCEPTED);
        MockHttpSession customerSession = sessionFor(customer);

        mockMvc.perform(post("/customer/review/new")
                        .session(customerSession)
                        .param("requestId", request.getId().toString())
                        .param("rating", "5")
                        .param("comment", "Great work"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/customer/dashboard?error=review_not_available"));

        assertEquals(0, reviewRepo.count());

        request.setStatus(ServiceRequest.COMPLETED);
        request.setPaymentStatus("PAID");
        serviceRequestRepo.save(request);

        mockMvc.perform(get("/customer/review/new")
                        .session(customerSession)
                        .param("requestId", request.getId().toString()))
                .andExpect(status().isOk());

        mockMvc.perform(post("/customer/review/new")
                        .session(customerSession)
                        .param("requestId", request.getId().toString())
                        .param("rating", "5")
                        .param("comment", "Great work"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/customer/dashboard?success=review_submitted"));

        assertEquals(1, reviewRepo.count());
        assertEquals(5.0, technicianRepo.findById(technician.getId()).orElseThrow().getRating());

        mockMvc.perform(post("/customer/review/new")
                        .session(customerSession)
                        .param("requestId", request.getId().toString())
                        .param("rating", "4")
                        .param("comment", "Second review"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/customer/dashboard?error=review_not_available"));

        assertEquals(1, reviewRepo.count());
    }

    @Test
    void chatUsesSessionSenderReturnsDtoAndBlocksNonParticipants() throws Exception {
        User customer = createUser("Chat Customer", "chat.customer@example.com", Role.CUSTOMER);
        User technicianUser = createUser("Chat Technician", "chat.tech@example.com", Role.TECHNICIAN);
        User outsider = createUser("Chat Outsider", "chat.outsider@example.com", Role.CUSTOMER);
        Technician technician = technicianRepo.findByUser_Id(technicianUser.getId()).orElseThrow();
        ServiceRequest request = createRequest(customer, technician, ServiceRequest.ASSIGNED);

        String payload = "{\"senderId\":" + outsider.getId() +
                ",\"receiverId\":" + technicianUser.getId() +
                ",\"requestId\":" + request.getId() +
                ",\"content\":\"Hello\"}";

        mockMvc.perform(post("/api/chat/send").session(sessionFor(customer))
                .contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/chat/{id}", request.getId()).session(sessionFor(technicianUser)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/technician/request/{id}/accept", request.getId()).session(sessionFor(technicianUser)))
                .andExpect(redirectedUrl("/technician/dashboard?success=request_accepted"));
        mockMvc.perform(get("/customer/dashboard").session(sessionFor(customer)))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Chat with technician")));
        mockMvc.perform(get("/customer/request/{id}", request.getId()).session(sessionFor(customer)))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Chat with technician")));
        mockMvc.perform(get("/technician/dashboard").session(sessionFor(technicianUser)))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Chat with customer")));
        String responseBody = mockMvc.perform(post("/api/chat/send")
                        .session(sessionFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.senderId").value(customer.getId()))
                .andExpect(jsonPath("$.receiverId").value(technicianUser.getId()))
                .andExpect(jsonPath("$.content").value("Hello"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(responseBody.contains("password"));
        assertFalse(responseBody.contains(customer.getPassword()));

        mockMvc.perform(get("/api/chat/{requestId}", request.getId()).session(sessionFor(outsider)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(403));

        mockMvc.perform(get("/api/chat/{requestId}", request.getId()).session(sessionFor(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content").value("Hello"))
                .andExpect(jsonPath("$[0].senderName").value("Chat Customer"));

        String question = "When did the leak start? " + "X".repeat(450);
        String reply = "{\"receiverId\":" + customer.getId() + ",\"requestId\":" + request.getId()
                + ",\"content\":\"" + question + "\"}";
        mockMvc.perform(post("/api/chat/send").session(sessionFor(technicianUser))
                        .contentType(MediaType.APPLICATION_JSON).content(reply))
                .andExpect(status().isOk()).andExpect(jsonPath("$.senderId").value(technicianUser.getId()));
        mockMvc.perform(get("/api/chat/{id}", request.getId()).session(sessionFor(customer)))
                .andExpect(header().string("X-Chat-Open","true"))
                .andExpect(jsonPath("$[1].content").value(question));
        mockMvc.perform(post("/technician/request/{id}/complete",request.getId()).session(sessionFor(technicianUser)))
                .andExpect(redirectedUrl("/technician/dashboard?success=request_completed"));
        mockMvc.perform(post("/api/chat/send").session(sessionFor(technicianUser))
                .contentType(MediaType.APPLICATION_JSON).content(reply)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/chat/{id}", request.getId()).session(sessionFor(customer)))
                .andExpect(header().string("X-Chat-Open","false"))
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void adminManagesActivityAndAccounts() throws Exception {
        User admin = createUser("Manager", "manage@example.com", Role.ADMIN);
        User customer = createUser("Client", "client@example.com", Role.CUSTOMER);
        User worker = createUser("Worker", "worker@example.com", Role.TECHNICIAN);
        Technician tech = technicianRepo.findByUser_Id(worker.getId()).orElseThrow();
        ServiceRequest job = createRequest(customer, tech, ServiceRequest.COMPLETED);
        var review = new com.fix.fixnow.model.Review();
        review.setUser(customer);
        review.setTechnician(tech);
        review.setRequest(job);
        review.setRating(4);
        review.setComment("Good");
        reviewRepo.save(review);
        var message = new com.fix.fixnow.model.Message();
        message.setRequest(job);
        message.setSender(customer);
        message.setReceiver(worker);
        message.setContent("Hello");
        messageRepo.save(message);
        MockHttpSession session = sessionFor(admin);
        var page = mockMvc.perform(get("/admin/dashboard").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/admin/manage/request/" + job.getId())))
                .andReturn();
        String token = ((org.springframework.security.web.csrf.CsrfToken) page.getRequest().getAttribute("_csrf")).getToken();
        String path = "/admin/manage/request/" + job.getId();
        mockMvc.perform(post(path).session(session).param("action","delete").param("confirm","yes"))
                .andExpect(redirectedUrl("/access-denied"));
        mockMvc.perform(post(path).session(session).param("_csrf",token).param("action","edit")
                .param("description","Fixed tap").param("location","Cairo"))
                .andExpect(redirectedUrl("/admin/dashboard"));
        assertEquals("Fixed tap", serviceRequestRepo.findById(job.getId()).orElseThrow().getDescription());
        mockMvc.perform(post("/admin/manage/review/" + review.getId()).session(session)
                .param("_csrf",token).param("action","edit").param("rating","3").param("comment","OK"));
        assertEquals(3, technicianRepo.findById(tech.getId()).orElseThrow().getRating());
        mockMvc.perform(post("/admin/manage/message/" + message.getId()).session(session)
                .param("_csrf",token).param("action","edit").param("content","Updated"));
        assertEquals("Updated", messageRepo.findById(message.getId()).orElseThrow().getContent());
        mockMvc.perform(post(path).session(session).param("_csrf",token).param("action","delete").param("confirm","yes"))
                .andExpect(redirectedUrl("/admin/dashboard"));
        assertEquals(0, serviceRequestRepo.count());
        assertEquals(0, reviewRepo.count());
        assertEquals(0, messageRepo.count());
        assertEquals(0, technicianRepo.findById(tech.getId()).orElseThrow().getRating());
        mockMvc.perform(post("/admin/manage/account/" + customer.getId()).session(session)
                .param("_csrf",token).param("action","delete").param("confirm","yes"));
        assertFalse(userRepo.existsById(customer.getId()));
    }

    @Test
    void onlyAdminsCanChangeAnUnstartedQuote() throws Exception {
        User admin = createUser("Owner", "owner@example.com", Role.ADMIN);
        User customer = createUser("Client", "client@example.com", Role.CUSTOMER);
        ServiceRequest job = createRequest(customer, null, ServiceRequest.PAYMENT_DUE);
        MockHttpSession manager = sessionFor(admin);
        MockHttpSession client = sessionFor(customer);
        String path = "/admin/manage/request/" + job.getId();
        var customerPage = mockMvc.perform(get("/customer/dashboard").session(client)).andReturn();
        String customerToken = ((org.springframework.security.web.csrf.CsrfToken)
                customerPage.getRequest().getAttribute("_csrf")).getToken();
        mockMvc.perform(post(path).session(client).param("_csrf", customerToken)
                .param("action","delete").param("confirm","yes")).andExpect(redirectedUrl("/access-denied"));
        var page = mockMvc.perform(get("/admin/dashboard").session(manager))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Changing service")))
                .andReturn();
        String token = ((org.springframework.security.web.csrf.CsrfToken) page.getRequest().getAttribute("_csrf")).getToken();
        mockMvc.perform(post(path).session(manager).param("_csrf", token).param("action","edit")
                .param("category","AC_REPAIR").param("urgency","NORMAL").param("description","Cooling")
                .param("location","Cairo")).andExpect(redirectedUrl("/admin/dashboard"));
        assertEquals("600.00", serviceRequestRepo.findById(job.getId()).orElseThrow().getDue().toString());
    }

    @Test
    void existingDepositOnlyRequiresRemainingBalance() {
        ServiceRequest legacy = new ServiceRequest();
        legacy.setStatus(ServiceRequest.DEPOSIT_DUE);
        legacy.setPriceEgp(new java.math.BigDecimal("500.00"));
        legacy.recordPayment(java.time.LocalDate.now());
        legacy.setTechnician(new Technician());
        legacy.setStatus(ServiceRequest.ACCEPTED);
        assertEquals(0, legacy.getTransferDue().signum());
        legacy.complete();
        assertEquals("250.00", legacy.getDue().toString());
        assertEquals(0, legacy.getTransferDue().signum());
        legacy.recordPayment(java.time.LocalDate.now());
        assertFalse(legacy.isPayable());
    }

    @Test
    void recoverStalledCheckoutWithoutCreatingAnotherPayment() throws Exception {
        User owner = createUser("Owner","buyer@example.com",Role.CUSTOMER);
        User other = createUser("Other","other@example.com",Role.CUSTOMER);
        ServiceRequest job = createRequest(owner,null,ServiceRequest.PAYMENT_DUE);
        job.setPriceEgp(new java.math.BigDecimal("625.00"));
        job.setPaymobOrderId("987");
        job.rememberCheckout("https://example.com/old");
        serviceRequestRepo.save(job);
        String path = "/customer/request/" + job.getId() + "/payment";
        mockMvc.perform(get(path).session(sessionFor(owner)))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Check payment status")));
        mockMvc.perform(post(path).session(sessionFor(other)).param("check","true"));
        org.mockito.Mockito.verify(paymob, org.mockito.Mockito.never()).inquire("987");
        org.mockito.Mockito.when(paymob.inquire("987"))
                .thenReturn(new com.fix.fixnow.service.PaymobService.Inquiry(null,"Pending"))
                .thenReturn(new com.fix.fixnow.service.PaymobService.Inquiry("1",null))
                .thenReturn(new com.fix.fixnow.service.PaymobService.Inquiry("62500","Declined",true))
                .thenReturn(new com.fix.fixnow.service.PaymobService.Inquiry("62500",null));
        mockMvc.perform(post(path).session(sessionFor(owner)).param("check","true"))
                .andExpect(flash().attribute("errorMessage","Pending"));
        mockMvc.perform(post(path).session(sessionFor(owner)).param("check","true"))
                .andExpect(redirectedUrl(path));
        assertNotNull(serviceRequestRepo.findById(job.getId()).orElseThrow().activeCheckout());
        mockMvc.perform(post(path).session(sessionFor(owner)).param("check","true"))
                .andExpect(redirectedUrl(path));
        ServiceRequest declined = serviceRequestRepo.findById(job.getId()).orElseThrow();
        assertNull(declined.activeCheckout());
        assertTrue(declined.isPayable());
        mockMvc.perform(post(path).session(sessionFor(owner)).param("check","true"))
                .andExpect(redirectedUrl("/customer/request/" + job.getId()));
        assertTrue(serviceRequestRepo.findById(job.getId()).orElseThrow().isPaymentHeld());
        org.mockito.Mockito.verify(paymob, org.mockito.Mockito.never()).createPaymentUrl(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void requestAndChatPhotosArePrivateValidatedAndDeletedWithJob() throws Exception {
        var buyer = createUser("Photo Buyer","pics@example.com",Role.CUSTOMER);
        var client = sessionFor(buyer);
        var worker = createUser("Photo Tech","ptech@example.com",Role.TECHNICIAN);
        var tech = sessionFor(worker);
        var outsider = sessionFor(createUser("Other","out@example.com",Role.CUSTOMER));
        var admin = sessionFor(createUser("Manager","manager@example.com",Role.ADMIN));
        var page = mockMvc.perform(get("/customer/request/new").session(client))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("multipart/form-data"))).andReturn();
        String csrf = ((org.springframework.security.web.csrf.CsrfToken) page.getRequest().getAttribute("_csrf")).getToken();
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(20, 20, 1), "png", out);
        var photo = new org.springframework.mock.web.MockMultipartFile("photos","sink.png","image/png",out.toByteArray());
        var invalid = new org.springframework.mock.web.MockMultipartFile("photos","bad.png","image/png",new byte[]{1,2});
        for (boolean valid : new boolean[]{false,true}) {
            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/customer/request/new")
                    .file(photo).file(valid ? photo : invalid).session(client).param("_csrf",csrf)
                    .param("category","PLUMBING").param("location","Cairo").param("urgency","NORMAL")
                    .param("description","Sink leak")).andExpect(status().is3xxRedirection());
            assertEquals(valid ? 1 : 0,serviceRequestRepo.count());
        }
        var job = serviceRequestRepo.findByUser_Id(buyer.getId()).get(0);
        String url = "/api/photos/request/" + job.getId() + "/1";
        mockMvc.perform(get(url).session(client)).andExpect(content().contentType(MediaType.IMAGE_JPEG));
        mockMvc.perform(get(url).session(tech)).andExpect(status().isNotFound());
        mockMvc.perform(get(url).session(outsider)).andExpect(status().isNotFound());
        job.setTechnician(technicianRepo.findByUser_Id(worker.getId()).orElseThrow());
        job.setStatus(ServiceRequest.ACCEPTED);
        serviceRequestRepo.save(job);
        mockMvc.perform(get(url).session(tech)).andExpect(status().isOk());
        mockMvc.perform(get("/technician/dashboard").session(tech))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(url)));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/chat/send")
                .file(photo).session(client).header("X-CSRF-TOKEN",csrf)
                .param("receiverId",worker.getId().toString()).param("requestId",job.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.photoCount").value(1));
        String attachment = "/api/photos/message/" + messageRepo.findAll().get(0).getId() + "/0";
        mockMvc.perform(get(attachment).session(tech)).andExpect(content().contentType(MediaType.IMAGE_JPEG));
        mockMvc.perform(get(attachment).session(outsider)).andExpect(status().isNotFound());
        mockMvc.perform(get(attachment).session(admin)).andExpect(status().isOk());
        var dashboard = mockMvc.perform(get("/admin/dashboard").session(admin))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(attachment))).andReturn();
        var token = (org.springframework.security.web.csrf.CsrfToken) dashboard.getRequest().getAttribute("_csrf");
        mockMvc.perform(post("/admin/manage/request/" + job.getId()).session(admin).param("_csrf",token.getToken())
                .param("action","delete").param("confirm","yes")).andExpect(flash().attributeExists("successMessage"));
        mockMvc.perform(get(attachment).session(client)).andExpect(status().isNotFound());
        mockMvc.perform(get(url).session(client)).andExpect(status().isNotFound());
    }

    private String csrfFor(MockHttpSession session, String path) throws Exception {
        var request = mockMvc.perform(get(path).session(session)).andExpect(status().isOk()).andReturn().getRequest();
        return ((org.springframework.security.web.csrf.CsrfToken) request.getAttribute("_csrf")).getToken();
    }

    @Test
    void liveChatModerationPreservesHistoryAndRestrictsControls() throws Exception {
        var manager = sessionFor(createUser("Manager", "manager@example.com", Role.ADMIN));
        var client = createUser("Client", "client@example.com", Role.CUSTOMER);
        var worker = createUser("Worker", "worker@example.com", Role.TECHNICIAN);
        var customer = sessionFor(client);
        var technician = sessionFor(worker);
        var job = createRequest(client, technicianRepo.findByUser_Id(worker.getId()).orElseThrow(), ServiceRequest.ACCEPTED);
        String url = "/admin/manage/moderation";
        String id = job.getId().toString();
        String payload = "{\"requestId\":" + id + ",\"receiverId\":" + worker.getId() + ",\"content\":\"First message\"}";
        mockMvc.perform(post("/api/chat/send").session(customer).contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk());
        mockMvc.perform(get("/admin/live-chat").session(customer)).andExpect(redirectedUrl("/access-denied"));
        var live = mockMvc.perform(get("/admin/live-chat").session(manager))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("First message")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Block chat"))).andReturn();
        String token = ((org.springframework.security.web.csrf.CsrfToken) live.getRequest().getAttribute("_csrf")).getToken();
        mockMvc.perform(post(url).session(manager).param("requestId",id).param("action","BLOCK_CHAT"))
                .andExpect(redirectedUrl("/access-denied"));
        mockMvc.perform(post(url).session(customer).param("_csrf",csrfFor(customer,"/customer/dashboard"))
                .param("requestId",id).param("action","BLOCK_CHAT").param("reason","Not allowed"))
                .andExpect(redirectedUrl("/access-denied"));
        mockMvc.perform(post(url).session(manager).param("_csrf",token).param("requestId",id)
                .param("action","BLOCK_CHAT").param("reason","Offensive language"))
                .andExpect(flash().attributeExists("successMessage"));
        mockMvc.perform(get("/api/chat/" + id).session(technician))
                .andExpect(header().string("X-Chat-Paused","true")).andExpect(jsonPath("$[0].content").value("First message"));
        mockMvc.perform(post("/api/chat/send").session(customer).contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(url).session(manager).param("_csrf",token).param("requestId",id)
                .param("action","WARN").param("accountId",client.getId().toString()).param("reason","Please remain respectful"))
                .andExpect(flash().attributeExists("successMessage"));
        mockMvc.perform(get("/api/moderation/notices").session(customer)).andExpect(jsonPath("$[0].text").value("Please remain respectful"));
        mockMvc.perform(get("/api/moderation/notices").session(technician)).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(post(url).session(manager).param("_csrf",token).param("requestId",id)
                .param("action","UNBLOCK_CHAT").param("reason","Resolved")).andExpect(flash().attributeExists("successMessage"));
        mockMvc.perform(post("/api/chat/send").session(customer).contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk());
        assertEquals(3,moderationRepo.count());
        mockMvc.perform(get("/admin/dashboard").session(manager))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Offensive language")));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value=Role.class, names={"CUSTOMER","TECHNICIAN"})
    void suspensionRevokesSessionsAndRequiresFreshLogin(Role role) throws Exception {
        User admin = createUser("Admin","admin@example.com",Role.ADMIN);
        User account = createUser("Target","target@example.com",role);
        var manager = sessionFor(admin);
        var stale = sessionFor(account);
        var otherSession = sessionFor(account);
        String token = csrfFor(manager,"/admin/dashboard");
        String url = "/admin/manage/moderation";
        mockMvc.perform(post(url).session(manager).param("_csrf",token).param("action","SUSPEND")
                .param("accountId",admin.getId().toString()).param("reason","Invalid")).andExpect(flash().attributeExists("errorMessage"));
        mockMvc.perform(post(url).session(manager).param("_csrf",token).param("action","SUSPEND")
                .param("accountId",account.getId().toString()).param("reason","Repeated abuse")).andExpect(flash().attributeExists("successMessage"));
        mockMvc.perform(get("/api/moderation/notices").session(stale)).andExpect(status().isUnauthorized());
        assertTrue(authService.login(account.getEmail(),"plain123").isEmpty());
        if (role == Role.TECHNICIAN) assertTrue(technicianRepo.findByAvailable(true).isEmpty());
        mockMvc.perform(post(url).session(manager).param("_csrf",token).param("action","RESTORE")
                .param("accountId",account.getId().toString()).param("reason","Resolved")).andExpect(flash().attributeExists("successMessage"));
        mockMvc.perform(get("/api/moderation/notices").session(otherSession)).andExpect(status().isUnauthorized());
        var login = mockMvc.perform(post("/login").param("email",account.getEmail()).param("password","plain123"))
                .andExpect(status().is3xxRedirection()).andReturn();
        mockMvc.perform(get("/api/moderation/notices").session((MockHttpSession)login.getRequest().getSession()))
                .andExpect(status().isOk());
        assertEquals(2,moderationRepo.count());
    }

    private User createUser(String name, String email, Role role) {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPhone("+201000000000");
        user.setPassword("plain123");
        user.setRole(role);
        return authService.register(user);
    }

    private ServiceRequest createRequest(User customer, Technician technician, String status) {
        ServiceRequest request = new ServiceRequest();
        request.setDescription("Test service request");
        request.setCategory("PLUMBING");
        request.setLocation("Cairo");
        request.setUrgency("NORMAL");
        request.setStatus(status);
        request.setUser(customer);
        request.setTechnician(technician);
        return serviceRequestRepo.save(request);
    }

    private MockHttpSession sessionFor(User user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionAuthConstants.AUTH_USER_ID, user.getId());
        session.setAttribute(SessionAuthConstants.AUTH_EMAIL, user.getEmail());
        session.setAttribute(SessionAuthConstants.AUTH_ROLE, user.getRole().name());
        session.setAttribute(SessionAuthConstants.AUTH_NAME, user.getName());
        return session;
    }
}
