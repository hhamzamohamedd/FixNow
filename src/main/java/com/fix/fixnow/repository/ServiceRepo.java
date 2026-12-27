package com.fix.fixnow.repository;
import com.fix.fixnow.model.Service;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface ServiceRepo extends JpaRepository<Service,Long> {
    List<Service> findByAvailableTrueOrderByNameAsc();
    List<Service> findByAvailableTrueAndNameContainingIgnoreCaseOrAvailableTrueAndDescriptionContainingIgnoreCase(String name, String description);
    List<Service> findByAvailableTrueAndCategoryIgnoreCaseOrderByBasePriceAsc(String category);
}
