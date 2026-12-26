package com.fix.fixnow.controller;

import com.fix.fixnow.model.Technician;
import com.fix.fixnow.model.User;
import com.fix.fixnow.repository.TechnicianRepo;
import com.fix.fixnow.repository.UserRepo;
import com.fix.fixnow.security.SessionAuthConstants;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class ProfileController {
    private static final String PHONE = "^\\+20[0-9]{10}$";
    private final UserRepo users;
    private final TechnicianRepo technicians;
    private final PasswordEncoder encoder;
    public ProfileController(UserRepo users, TechnicianRepo technicians, PasswordEncoder encoder) {
        this.users = users; this.technicians = technicians; this.encoder = encoder;
    }
    @GetMapping("/profile")
    public String page(HttpSession session, Model model) {
        User user = current(session);
        if (user == null) return "redirect:/login";
        model.addAttribute("user", user);
        model.addAttribute("technician", technicians.findByUser_Id(user.getId()).orElse(null));
        return "profile";
    }
    @PostMapping("/profile")
    public String update(@RequestParam String name, @RequestParam String phone,
                         @RequestParam(required = false) String skill,
                         @RequestParam(required = false) String description,
                         @RequestParam String oldPassword, @RequestParam(required = false) String newPassword,
                         HttpSession session, RedirectAttributes flash) {
        User user = current(session);
        if (user == null) return "redirect:/login";
        name = name == null ? "" : name.strip();
        phone = phone == null ? "" : phone.strip();
        if (name.isBlank() || name.length() > 100 || !phone.matches(PHONE)) {
            flash.addFlashAttribute("errorMessage", "Use a name and Egyptian number like +201012345678.");
            return "redirect:/profile";
        }
        String requestedPassword = newPassword == null ? "" : newPassword;
        boolean changingPassword = !requestedPassword.isBlank();
        if (changingPassword && (oldPassword == null || !encoder.matches(oldPassword, user.getPassword()))) {
            flash.addFlashAttribute("errorMessage", "The old password is incorrect. Password was not changed.");
            return "redirect:/profile";
        }
        if (changingPassword && requestedPassword.length() < 8) {
            flash.addFlashAttribute("errorMessage", "The new password must be at least 8 characters.");
            return "redirect:/profile";
        }
        Technician technician = technicians.findByUser_Id(user.getId()).orElse(null);
        if (technician != null) {
            technician.setPendingName(name);
            technician.setPendingSkill(skill == null ? technician.getSkill() : skill.strip());
            technician.setPendingDescription(description == null ? "" : description.strip());
            user.setPendingName(name);
            user.setPendingPhone(phone);
            flash.addFlashAttribute("successMessage", "Profile changes were sent to the admin for approval.");
        } else {
            user.setName(name); user.setPhone(phone);
            session.setAttribute(SessionAuthConstants.AUTH_NAME, name);
            flash.addFlashAttribute("successMessage", "Profile updated.");
        }
        if (changingPassword) user.setPassword(encoder.encode(requestedPassword));
        users.save(user);
        if (technician != null) technicians.save(technician);
        return "redirect:/profile";
    }
    private User current(HttpSession session) {
        Object value = session.getAttribute(SessionAuthConstants.AUTH_USER_ID);
        return value instanceof Number n ? users.findById(n.longValue()).orElse(null) : null;
    }
}
