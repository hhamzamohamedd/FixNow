package com.fix.fixnow;

import com.fix.fixnow.model.*;
import com.fix.fixnow.repository.ServiceRequestRepo;
import com.fix.fixnow.repository.UserRepo;
import com.fix.fixnow.security.SessionAuthConstants;
import com.fix.fixnow.service.AuthService;
import com.fix.fixnow.service.CustomerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"fixnow.payment.mode=demo","spring.datasource.url=jdbc:h2:mem:demopay;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
class DemoCheckoutTests {
    @Autowired MockMvc mvc;
    @Autowired AuthService auth;
    @Autowired CustomerService customers;
    @Autowired ServiceRequestRepo requests;
    @Autowired UserRepo users;

    private User create(String name, Role role) {
        return auth.register(new User(null, name, name + "@example.com", "password", role), "Plumbing", null);
    }

    private MockHttpSession session(User user) {
        var session = new MockHttpSession();
        session.setAttribute(SessionAuthConstants.AUTH_USER_ID, user.getId());
        session.setAttribute(SessionAuthConstants.AUTH_EMAIL, user.getEmail());
        session.setAttribute(SessionAuthConstants.AUTH_ROLE, user.getRole().name());
        session.setAttribute(SessionAuthConstants.AUTH_NAME, user.getName());
        return session;
    }

    private String token(MvcResult result) {
        return ((CsrfToken) result.getRequest().getAttribute("_csrf")).getToken();
    }

    private ServiceRequest booking(User user) {
        var job = new ServiceRequest();
        job.setUser(user);
        job.setDescription("Sink leak");
        job.setLocation("Cairo");
        job.setCategory("PLUMBING");
        job.setUrgency("NORMAL");
        return customers.createRequest(job);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 1, 2, 3, 4, 5})
    @org.springframework.transaction.annotation.Transactional
    void reviewConfirmSaveAndReuse(int rating) throws Exception {
        var buyer = create("Buyer", Role.CUSTOMER);
        var other = create("Other", Role.CUSTOMER);
        var plumber = create("Plumber", Role.TECHNICIAN);
        var session = session(buyer);
        var job = booking(buyer);
        String path = "/customer/request/" + job.getId() + "/payment";
        mvc.perform(get(path).session(session(other))).andExpect(redirectedUrl("/access-denied"));
        var page = mvc.perform(get(path).session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Review payment")))
                .andExpect(content().string(containsString("500.00 EGP"))).andReturn();
        String csrf = token(page);
        mvc.perform(post(path).session(session).param("action","confirm").param("_csrf",csrf))
                .andExpect(flash().attributeExists("errorMessage"));
        var review = mvc.perform(post(path).session(session).param("_csrf",csrf).param("action","review")
                        .param("card","VISA").param("save","true"))
                .andExpect(content().string(containsString("Confirm and pay 250.00 EGP"))).andReturn();
        assertNull(users.findById(buyer.getId()).orElseThrow().getDemoCard());
        String nonce = (String) review.getModelAndView().getModel().get("nonce");
        mvc.perform(post(path).session(session).param("_csrf",csrf).param("action","confirm").param("nonce",nonce))
                .andExpect(redirectedUrl(path));
        ServiceRequest paid = requests.findById(job.getId()).orElseThrow();
        String depositReceipt = paid.getDemoReceipt();
        assertTrue(paid.isPaymentHeld());
        assertNotNull(paid.getTechnician());
        assertEquals("125.00",paid.getCommission().toString());
        assertEquals(0,paid.getTransferDue().signum());
        mvc.perform(post(path).session(session).param("_csrf",csrf).param("action","confirm").param("nonce",nonce));
        mvc.perform(get(path).session(session)).andExpect(content().string(containsString(depositReceipt)));
        assertEquals(DemoCard.VISA, users.findById(buyer.getId()).orElseThrow().getDemoCard());
        assertNull(users.findById(other.getId()).orElseThrow().getDemoCard());
        assertEquals("DEPOSIT_PAID", paid.getPaymentStatus());
        assertEquals("250.00", paid.getHeldAmount().toString());
        assertFalse(paid.isPayable());
        mvc.perform(post("/technician/request/{id}/accept",job.getId()).session(session(plumber)));
        mvc.perform(post("/technician/request/{id}/complete",job.getId()).session(session(plumber)));
        mvc.perform(get("/customer/dashboard").session(session)).andExpect(redirectedUrl(path));
        mvc.perform(get(path).session(session)).andExpect(content().string(containsString("Pay remaining balance")));
        mvc.perform(post(path).session(session).param("_csrf",csrf).param("action","confirm").param("nonce",nonce))
                .andExpect(flash().attributeExists("errorMessage"));
        assertEquals(0, requests.findById(job.getId()).orElseThrow().getTransferDue().signum());
        var balance = mvc.perform(post(path).session(session).param("_csrf",csrf).param("action","review")
                .param("saved","true")).andExpect(content().string(containsString("Confirm and pay 250.00 EGP"))).andReturn();
        assertTrue(balance.getResponse().getContentAsString().contains("Skip review"));
        mvc.perform(post(path).session(session).param("_csrf",csrf).param("action","confirm")
                .param("rating", Integer.toString(rating)).param("comment", "Service feedback")
                .param("nonce",(String) balance.getModelAndView().getModel().get("nonce")));
        var settled = requests.findById(job.getId()).orElseThrow();
        assertEquals("PAID",settled.getPaymentStatus());
        assertEquals(rating, settled.getCheckoutRating());
        boolean held = rating >= 1 && rating <= 3;
        assertEquals(held, settled.isPayoutOnHold());
        assertEquals(held, settled.getFinalTransfer() == null);
        var manager = session(create("Manager",Role.ADMIN));
        String send = "/admin/manage/request/" + job.getId() + "/warning";
        if (!held) {
            var noWarning = mvc.perform(get("/admin/dashboard").session(manager))
                    .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Send warning")))).andReturn();
            mvc.perform(post(send).session(manager).param("_csrf",token(noWarning)).param("message","Invalid"))
                    .andExpect(flash().attributeExists("errorMessage"));
            assertNull(settled.getWarning());
        }
        if (held) {
            assertEquals("375.00",settled.getTransferDue().toString());
            assertFalse(settled.recordTransfer(settled.getTransferDue(), "bypass", true));
            mvc.perform(get("/technician/dashboard").session(session(plumber)))
                    .andExpect(content().string(containsString("Awaiting admin approval")))
                    .andExpect(model().attribute("totalEarningsEgp",java.math.BigDecimal.ZERO));
            var adminPage = mvc.perform(get("/admin/dashboard").session(manager))
                    .andExpect(model().attribute("held",new java.math.BigDecimal("375.00")))
                    .andExpect(content().string(containsString("Approve demo payout")))
                    .andExpect(content().string(containsString("Service feedback"))).andReturn();
            String warning = "Please call the customer before arriving.";
            mvc.perform(post(send).session(session).param("_csrf",csrf).param("message",warning))
                    .andExpect(redirectedUrl("/access-denied"));
            mvc.perform(post(send).session(manager).param("_csrf",token(adminPage)).param("message","  "))
                    .andExpect(flash().attributeExists("errorMessage"));
            mvc.perform(post(send).session(manager).param("_csrf",token(adminPage)).param("message",warning))
                    .andExpect(flash().attributeExists("successMessage"));
            mvc.perform(post(send).session(manager).param("_csrf",token(adminPage)).param("message","Duplicate"))
                    .andExpect(flash().attributeExists("errorMessage"));
            String acknowledge = "/technician/warnings/" + job.getId() + "/acknowledge";
            var stranger = session(create("AnotherTech",Role.TECHNICIAN));
            var unrelated = mvc.perform(get("/technician/dashboard").session(stranger))
                    .andExpect(content().string(org.hamcrest.Matchers.not(containsString(warning)))).andReturn();
            mvc.perform(post(acknowledge).session(stranger).param("_csrf",token(unrelated)))
                    .andExpect(redirectedUrl("/access-denied"));
            var recipient = session(plumber);
            var notice = mvc.perform(get("/technician/dashboard").session(recipient))
                    .andExpect(content().string(containsString(warning)))
                    .andExpect(content().string(containsString("Acknowledge warning"))).andReturn();
            mvc.perform(post(acknowledge).session(recipient).param("_csrf",token(notice)))
                    .andExpect(flash().attributeExists("successMessage"));
            mvc.perform(get("/admin/dashboard").session(manager))
                    .andExpect(content().string(containsString("Warning acknowledged")));
            assertTrue(settled.isPayoutOnHold());
            String approval = "/admin/manage/payout/" + job.getId() + "/approve";
            mvc.perform(post(approval).session(session).param("_csrf",csrf)).andExpect(redirectedUrl("/access-denied"));
            mvc.perform(post(approval).session(manager).param("_csrf",token(adminPage)))
                    .andExpect(flash().attribute("transferMessage",containsString("released")));
            mvc.perform(post(approval).session(manager).param("_csrf",token(adminPage)))
                    .andExpect(flash().attribute("transferMessage",containsString("no payout")));
        }
        var released = requests.findById(job.getId()).orElseThrow();
        assertTrue(released.getFinalTransfer().startsWith(held ? "APPROVED-" : "AUTO-"));
        assertEquals(0,released.getTransferDue().signum());
        mvc.perform(get("/technician/dashboard").session(session(plumber)))
                .andExpect(model().attribute("totalEarningsEgp",new java.math.BigDecimal("375.00")));
        assertEquals(depositReceipt, settled.getDemoDepositReceipt());
        assertNotEquals(depositReceipt, settled.getDemoReceipt());
        mvc.perform(get(path).session(session)).andExpect(content().string(containsString(depositReceipt)))
                .andExpect(content().string(containsString(settled.getDemoReceipt())));
        var next = booking(buyer);
        String second = "/customer/request/" + next.getId() + "/payment";
        mvc.perform(get(second).session(session)).andExpect(content().string(containsString("Use saved card")));
        var repeat = mvc.perform(post(second).session(session).param("_csrf",csrf).param("action","review")
                .param("saved","true")).andExpect(model().attribute("choice", DemoCard.VISA)).andReturn();
        mvc.perform(post(second).session(session).param("_csrf",csrf).param("action","confirm")
                .param("nonce",(String) repeat.getModelAndView().getModel().get("nonce")));
        assertTrue(requests.findById(next.getId()).orElseThrow().isPaymentHeld());
    }

    @Test
    void walletRequiresCsrfAndSupportsRemoval() throws Exception {
        var user = create("Wallet", Role.CUSTOMER);
        var session = session(user);
        String path = "/customer/wallet";
        String csrf = token(mvc.perform(get(path).session(session)).andExpect(status().isOk()).andReturn());
        mvc.perform(post(path).session(session).param("action","save").param("card","VISA"))
                .andExpect(redirectedUrl("/access-denied"));
        mvc.perform(post(path).session(session).param("action","save").param("card","MASTERCARD").param("_csrf",csrf));
        mvc.perform(get("/customer/dashboard").session(session)).andExpect(content().string(containsString("4444")));
        mvc.perform(get(path).session(session)).andExpect(content().string(containsString("Remove card")));
        mvc.perform(post(path).session(session).param("action","remove").param("_csrf",csrf));
        assertNull(users.findById(user.getId()).orElseThrow().getDemoCard());
    }
}
