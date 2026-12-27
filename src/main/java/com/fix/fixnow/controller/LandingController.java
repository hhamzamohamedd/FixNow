package com.fix.fixnow.controller;

import com.fix.fixnow.repository.ServiceRepo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class LandingController {
    private final ServiceRepo services;

    public LandingController(ServiceRepo services) {
        this.services = services;
    }

    @GetMapping("/ac-repair-cairo")
    public String acRepair(Model model) {
        model.addAttribute("services", services.findByAvailableTrueOrderByNameAsc().stream()
                .filter(service -> "AC_REPAIR".equalsIgnoreCase(service.getCategory()))
                .toList());
        return "ac-repair";
    }
}
