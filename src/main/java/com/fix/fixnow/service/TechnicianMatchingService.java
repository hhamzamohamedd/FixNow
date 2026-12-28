package com.fix.fixnow.service;

import com.fix.fixnow.model.ServiceCategory;
import com.fix.fixnow.model.Technician;
import com.fix.fixnow.repository.TechnicianRepo;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

@Service
public class TechnicianMatchingService {

    private final TechnicianRepo technicianRepo;

    public TechnicianMatchingService(TechnicianRepo technicianRepo) {
        this.technicianRepo = technicianRepo;
    }

    public List<Technician> findAvailableMatches(String category) {
        return technicianRepo.findByAvailable(true).stream()
                .filter(technician -> matchesCategory(technician, category))
                .toList();
    }

    public boolean matchesCategory(Technician technician, String category) {
        if (technician == null) {
            return false;
        }
        String skill = canonicalSkill(technician.getSkill());
        return !skill.isBlank() && ("general maintenance".equals(skill) || skill.equals(canonicalSkill(category)));
    }

    public String canonicalSkill(String value) {
        return ServiceCategory.find(value)
                .map(category -> category.getLabel().toLowerCase(Locale.ROOT))
                .orElseGet(() -> normalize(value));
    }

    private String normalize(String value) {
        return String.valueOf(value == null ? "" : value)
                .replace('_', ' ')
                .replace('-', ' ')
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
