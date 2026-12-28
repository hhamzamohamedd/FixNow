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
 @GetMapping("/catalog") public String catalog(@RequestParam(required=false) String q,@RequestParam(required=false) String category,@RequestParam(defaultValue="name") String sort,Model m){
  List<Service> all=repo.findByAvailableTrueOrderByNameAsc();
  String term=q==null?"":q.trim().toLowerCase();
  var s=all.stream().filter(x->(x.getName()+" "+x.getDescription()).toLowerCase().contains(term))
    .filter(x->category==null||category.isBlank()||key(x).equalsIgnoreCase(category));
  if("price".equals(sort))s=s.sorted(java.util.Comparator.comparing(Service::getBasePrice));
  var shown=s.toList();
  var groups=shown.stream().collect(java.util.stream.Collectors.groupingBy(CatalogController::key,java.util.TreeMap::new,java.util.stream.Collectors.toList()));
  m.addAttribute("categories",all.stream().map(CatalogController::key).distinct().sorted().toList());
  m.addAttribute("groups",groups);m.addAttribute("total",shown.size());
  m.addAttribute("q",q);m.addAttribute("category",category);m.addAttribute("sort",sort);return "catalog";}
 private static String key(Service s){return String.valueOf(s.getCategory()).trim().toUpperCase(java.util.Locale.ROOT);}
 @GetMapping("/catalog/{id}") public String detail(@PathVariable Long id,Model m){return repo.findById(id).filter(Service::isAvailable).map(s->{m.addAttribute("service",s);return "service-detail";}).orElse("redirect:/catalog");}
}
