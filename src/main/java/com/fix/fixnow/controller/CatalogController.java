package com.fix.fixnow.controller;
import com.fix.fixnow.model.Service;
import com.fix.fixnow.repository.ServiceRepo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import java.util.List;
@Controller public class CatalogController {
 private final ServiceRepo repo; public CatalogController(ServiceRepo repo){this.repo=repo;}
 @GetMapping("/") public String home(Model m){m.addAttribute("services",repo.findByAvailableTrueOrderByNameAsc().stream().limit(6).toList());return "home";}
 @GetMapping("/catalog") public String catalog(@RequestParam(required=false) String q,@RequestParam(required=false) String category,@RequestParam(defaultValue="name") String sort,Model m){List<Service> s=repo.findByAvailableTrueOrderByNameAsc();if(q!=null&&!q.isBlank())s=s.stream().filter(x->(x.getName()+" "+x.getDescription()).toLowerCase().contains(q.toLowerCase())).toList();if(category!=null&&!category.isBlank())s=s.stream().filter(x->x.getCategory().equalsIgnoreCase(category)).toList();if("price".equals(sort))s=s.stream().sorted(java.util.Comparator.comparing(Service::getBasePrice)).toList();m.addAttribute("services",s);m.addAttribute("q",q);m.addAttribute("category",category);return "catalog";}
 @GetMapping("/catalog/{id}") public String detail(@PathVariable Long id,Model m){return repo.findById(id).filter(Service::isAvailable).map(s->{m.addAttribute("service",s);return "service-detail";}).orElse("redirect:/catalog");}
}
