package com.fix.fixnow.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

@Entity
@Table(name = "technicians")
//Technician = b yshtghl or b enfz requests w yakhod ratings
public class Technician {
@Id
@GeneratedValue(strategy = GenerationType.IDENTITY)
     private Long id; // primary key
    @NotBlank
    @Size(max = 100)
    private  String name;

    @NotBlank
    @Size(max = 100)
    private  String skill; // zay plumbing / electric

    @Size(max = 500)
    private String description;
    private String pendingName;
    private String pendingSkill;
    private String pendingDescription;

    @DecimalMin("0.0")
    @DecimalMax("5.0")
    private  double rating;
    private boolean available = true;

    @NotNull
    @OneToOne(fetch = FetchType.LAZY)
    // NOTE: Enforce a real FK after existing technician rows are verified to have matching users.
    @JoinColumn(name = "user_id", unique = true, foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    private User user;

    @OneToMany(mappedBy = "technician")    // tech wa7ed yshof kaza request
    private List<ServiceRequest> requests;

    @OneToMany(mappedBy = "technician")    // tech leeh kaza review
    private List<Review> reviews;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSkill() {
        return skill;
    }

    public void setSkill(String skill) {
        this.skill = skill;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
    public String getPendingName() { return pendingName; }
    public void setPendingName(String value) { pendingName = value; }
    public String getPendingSkill() { return pendingSkill; }
    public void setPendingSkill(String value) { pendingSkill = value; }
    public String getPendingDescription() { return pendingDescription; }
    public void setPendingDescription(String value) { pendingDescription = value; }

    public double getRating() {
        return rating;
    }

    public void setRating(double rating) {
        this.rating = rating;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public List<ServiceRequest> getRequests() {
        return requests;
    }

    public void setRequests(List<ServiceRequest> requests) {
        this.requests = requests;
    }

    public List<Review> getReviews() {
        return reviews;
    }

    public void setReviews(List<Review> reviews) {
        this.reviews = reviews;
    }

    public Technician(){

}


}
