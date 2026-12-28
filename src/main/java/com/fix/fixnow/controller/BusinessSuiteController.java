package com.fix.fixnow.controller;

import com.fix.fixnow.service.BusinessSuiteService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.stream.Collectors;

/** CRM, ERP and SCM pages. /admin/** is already restricted to ADMIN in SecurityConfig. */
@Controller
@RequestMapping("/admin/business")
public class BusinessSuiteController {
    private final BusinessSuiteService suite;

    public BusinessSuiteController(BusinessSuiteService suite) {
        this.suite = suite;
    }

    @GetMapping("/crm")
    public String crm(Model model) {
        var customers = suite.customers();
        model.addAttribute("customers", customers);
        model.addAttribute("names", customers.stream()
                .collect(Collectors.toMap(c -> c.id(), c -> c.name())));
        model.addAttribute("notes", suite.openNotes());
        model.addAttribute("today", BusinessSuiteService.today());
        return "business/crm";
    }

    @PostMapping("/crm/notes")
    public String addNote(@RequestParam Long customerId, @RequestParam String note,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate followUp,
                          RedirectAttributes flash) {
        return run(() -> suite.addNote(customerId, note, followUp), "Note saved.", "crm", flash);
    }

    @PostMapping("/crm/notes/{id}/done")
    public String completeNote(@PathVariable Long id, RedirectAttributes flash) {
        return run(() -> suite.completeNote(id), "Follow-up completed.", "crm", flash);
    }

    @GetMapping("/scm")
    public String scm(Model model) {
        var suppliers = suite.suppliers();
        model.addAttribute("suppliers", suppliers);
        model.addAttribute("supplierNames", suppliers.stream()
                .collect(Collectors.toMap(s -> s.getId(), s -> s.getName())));
        model.addAttribute("parts", suite.parts());
        model.addAttribute("jobs", suite.activeJobs());
        model.addAttribute("movements", suite.movements());
        return "business/scm";
    }

    @PostMapping("/scm/suppliers")
    public String addSupplier(@RequestParam String name, @RequestParam(required = false) String phone,
                              RedirectAttributes flash) {
        return run(() -> suite.addSupplier(name, phone), "Supplier added.", "scm", flash);
    }

    @PostMapping("/scm/parts")
    public String addPart(@RequestParam String name, @RequestParam(required = false) Long supplierId,
                          @RequestParam BigDecimal unitCost, @RequestParam int reorderLevel,
                          RedirectAttributes flash) {
        return run(() -> suite.addPart(name, supplierId, unitCost, reorderLevel), "Part added.", "scm", flash);
    }

    @PostMapping("/scm/purchase")
    public String purchase(@RequestParam Long partId, @RequestParam int quantity,
                           @RequestParam BigDecimal unitCost, RedirectAttributes flash) {
        return run(() -> suite.purchase(partId, quantity, unitCost), "Stock received.", "scm", flash);
    }

    @PostMapping("/scm/use")
    public String use(@RequestParam Long partId, @RequestParam int quantity,
                      @RequestParam Long requestId, RedirectAttributes flash) {
        return run(() -> suite.useOnJob(partId, quantity, requestId), "Part recorded on the job.", "scm", flash);
    }

    @GetMapping("/erp")
    public String erp(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                      Model model) {
        LocalDate today = BusinessSuiteService.today();
        LocalDate start = from == null ? today.withDayOfMonth(1) : from;
        LocalDate end = to == null ? today : to;
        model.addAttribute("from", start.toString());
        model.addAttribute("to", end.toString());
        model.addAttribute("report", suite.report(start, end));
        return "business/erp";
    }

    private String run(Runnable action, String success, String page, RedirectAttributes flash) {
        try {
            action.run();
            flash.addFlashAttribute("successMessage", success);
        } catch (IllegalArgumentException ex) {
            flash.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/business/" + page;
    }
}
