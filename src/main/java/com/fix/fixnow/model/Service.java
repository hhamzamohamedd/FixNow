package com.fix.fixnow.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

@Entity
@Table(name = "services")
public class Service {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @NotBlank @Size(max = 120) private String name;
    @NotBlank @Size(max = 1000) private String description;
    @NotBlank @Size(max = 80) private String category;
    @Size(max = 255) private String image;
    @NotNull @DecimalMin("0.01") @Column(precision=10, scale=2) private BigDecimal basePrice;
    private boolean available = true;
    public Long getId(){return id;} public void setId(Long id){this.id=id;}
    public String getName(){return name;} public void setName(String v){name=v;}
    public String getDescription(){return description;} public void setDescription(String v){description=v;}
    public String getCategory(){return category;} public void setCategory(String v){category=v;}
    public String getImage(){return image;} public void setImage(String v){image=v;}
    public BigDecimal getBasePrice(){return basePrice;} public void setBasePrice(BigDecimal v){basePrice=v;}
    public boolean isAvailable(){return available;} public void setAvailable(boolean v){available=v;}
}
