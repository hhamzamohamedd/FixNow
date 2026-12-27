package com.fix.fixnow.config;
import com.fix.fixnow.model.Service;
import com.fix.fixnow.repository.ServiceRepo;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.math.BigDecimal;
import java.util.List;
@Configuration
public class ServiceCatalogInitializer {
 @Bean CommandLineRunner seedServices(ServiceRepo repo) { return args -> { if(repo.count()>0)return; repo.saveAll(List.of(
  service("Leak repair","Fix leaking pipes and taps","PLUMBING",500,"/images/services/plumbing.svg"), service("Drain cleaning","Clear blocked drains","PLUMBING",450,"/images/services/plumbing.svg"),
  service("Electrical repair","Safe electrical fault repair","ELECTRICITY",450,"/images/services/electricity.svg"), service("Lighting installation","Install lights and switches","ELECTRICITY",400,"/images/services/electricity.svg"),
  service("AC maintenance","Clean and service your AC","AC_REPAIR",600,"/images/services/ac.svg"), service("AC cooling repair","Restore AC cooling","AC_REPAIR",750,"/images/services/ac.svg"),
  service("Lock replacement","Replace locks and cylinders","LOCKSMITH",350,"/images/services/locksmith.svg"), service("Emergency unlock","Fast door unlocking","LOCKSMITH",400,"/images/services/locksmith.svg"),
  service("Appliance repair","Repair household appliances","APPLIANCE",550,"/images/services/appliance.svg"), service("General maintenance","Small home repairs","GENERAL",300,"/images/services/general.svg")
 ));}; }
 private Service service(String n,String d,String c,int p,String i){Service s=new Service();s.setName(n);s.setDescription(d);s.setCategory(c);s.setBasePrice(BigDecimal.valueOf(p));s.setImage(i);return s;}
}
