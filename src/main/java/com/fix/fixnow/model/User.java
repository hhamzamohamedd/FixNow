package com.fix.fixnow.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

@Entity
@Table(name = "users")
public class User {
    private Boolean suspended;
    private Long sessionVersion;

    public boolean isSuspended() { return Boolean.TRUE.equals(suspended); }
    @JsonIgnore
    public long getSessionVersion() { return sessionVersion == null ? 0 : sessionVersion; }

    public void setSuspended(boolean value) {
        if (role == Role.ADMIN) throw new IllegalStateException("Admin accounts are protected");
        if (value && !isSuspended()) sessionVersion = getSessionVersion() + 1;
        suspended = value;
    }

    @JsonIgnore
    private String cardToken;

    @JsonIgnore
    private String saveCardOrder;

    @JsonIgnore
    public String getCardToken() { return cardToken; }
    public void cancelCardSave(String order) {
        if (order != null && order.equals(saveCardOrder)) saveCardOrder = null;
    }
    public void requestCardSave(String order) { saveCardOrder = order; }
    public boolean saveCard(String order, String token) {
        if (order == null || !order.equals(saveCardOrder)) return false;
        cardToken = token;
        saveCardOrder = null;
        return true;
    }
    public void forgetCard() { cardToken = null; saveCardOrder = null; }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Size(max = 100)
    private String name;

    @NotBlank
    @Email
    @Size(max = 254)
    @Column(unique = true, nullable = false)
    private String email;

    @NotBlank
    @Size(min = 8, max = 100)
    @JsonIgnore
    private String password;

    @Pattern(regexp = "^01[0-9]{9}$", message = "Phone number must contain 11 digits and start with 01.")
    @Column(unique = true)
    private String phone;

    @JsonIgnore private String pendingName;
    @JsonIgnore private String pendingPhone;

    @NotNull
    @Enumerated(EnumType.STRING)
    private Role role;

    @OneToMany(mappedBy = "user")
    private List<ServiceRequest> requests;

    @OneToMany(mappedBy = "user")
    private List<Review> reviews;

    public User() {}

    public User(Long id, String name, String email, String password, Role role) {
        this.id = id;
        this.name = name;
        this.email = email;
        this.password = password;
        this.role = role;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getPendingName() { return pendingName; }
    public void setPendingName(String pendingName) { this.pendingName = pendingName; }
    public String getPendingPhone() { return pendingPhone; }
    public void setPendingPhone(String pendingPhone) { this.pendingPhone = pendingPhone; }

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public List<ServiceRequest> getRequests() { return requests; }
    public void setRequests(List<ServiceRequest> requests) { this.requests = requests; }

    public List<Review> getReviews() { return reviews; }
    public void setReviews(List<Review> reviews) { this.reviews = reviews; }
}
