package com.fix.fixnow.service;

import com.fix.fixnow.model.Role;
import com.fix.fixnow.model.User;
import com.fix.fixnow.repository.TechnicianRepo;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.HashMap;
import java.util.Map;

@Service
public class TechnicianPresence {
    private static final String KEY = TechnicianPresence.class.getName();
    private final Map<Account, Integer> sessions = new HashMap<>();
    private volatile long revision;

    public long revision() {
        return revision;
    }

    private synchronized void connected(Account account) {
        if (sessions.merge(account, 1, Integer::sum) == 1) revision++;
    }

    private synchronized void disconnected(Account account) {
        if (sessions.computeIfPresent(account, (key, n) -> n == 1 ? null : n - 1) == null) revision++;
    }

    private synchronized Set<Account> onlineAccounts() {
        return Set.copyOf(sessions.keySet());
    }
    private final TechnicianRepo technicians;

    public TechnicianPresence(TechnicianRepo technicians) {
        this.technicians = technicians;
    }

    public void onLogin(HttpSession session, User user) {
        if (user.getRole() == Role.TECHNICIAN && session.getAttribute(KEY) instanceof Login login
                && login.account.equals(new Account(user))) return;
        session.removeAttribute(KEY);
        if (user.getRole() == Role.TECHNICIAN) {
            session.setAttribute(KEY, new Login(user));
        }
    }

    public long countAvailable() {
        Set<Account> online = onlineAccounts();
        if (online.isEmpty()) return 0;
        return technicians.findAvailableAccounts().stream()
                .filter(user -> online.contains(new Account(user)))
                .count();
    }

    private record Account(Long id, long version, String email) {
        Account(User user) {
            this(user.getId(), user.getSessionVersion(), user.getEmail());
        }
    }

    // Each browser session has its own binding, removed on logout or timeout.
    private final class Login implements HttpSessionBindingListener {
        private final Account account;

        Login(User user) {
            account = new Account(user);
        }

        @Override
        public void valueBound(HttpSessionBindingEvent event) {
            connected(account);
        }

        @Override
        public void valueUnbound(HttpSessionBindingEvent event) {
            disconnected(account);
        }
    }
}
