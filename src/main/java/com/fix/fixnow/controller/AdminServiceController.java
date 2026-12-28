package com.fix.fixnow.controller;
import com.fix.fixnow.model.Service;
import com.fix.fixnow.model.ServiceCategory;
import com.fix.fixnow.repository.ServiceRepo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.math.BigDecimal;
@Controller @RequestMapping("/admin/services") public class AdminServiceController {
 private final ServiceRepo repo; public AdminServiceController(ServiceRepo repo){this.repo=repo;}
 @GetMapping public String list(Model m){var services=repo.findAll();m.addAttribute("services",services);m.addAttribute("categories",ServiceCategory.values());
  m.addAttribute("selected",services.stream().collect(java.util.stream.Collectors.toMap(Service::getId,s->ServiceCategory.codeOf(s.getCategory()))));m.addAttribute("service",new Service());return "admin-services";}
 @PostMapping public String save(@ModelAttribute Service service,RedirectAttributes flash){service.setCategory(ServiceCategory.codeOf(service.getCategory()));if(service.getId()!=null){var old=repo.findById(service.getId()).orElse(null);if(old!=null){old.setName(service.getName());old.setDescription(service.getDescription());old.setCategory(service.getCategory());old.setImage(service.getImage());old.setBasePrice(service.getBasePrice());old.setAvailable(service.isAvailable());repo.save(old);}}else repo.save(service);flash.addFlashAttribute("successMessage","Service saved / تم حفظ الخدمة");return "redirect:/admin/services";}
 @PostMapping("/{id}/delete") public String delete(@PathVariable Long id,RedirectAttributes flash){repo.deleteById(id);flash.addFlashAttribute("successMessage","Service deleted / تم حذف الخدمة");return "redirect:/admin/services";}
 @PostMapping("/{id}/toggle") public String toggle(@PathVariable Long id,RedirectAttributes flash){repo.findById(id).ifPresent(s->{s.setAvailable(!s.isAvailable());repo.save(s);});return "redirect:/admin/services";}
}
