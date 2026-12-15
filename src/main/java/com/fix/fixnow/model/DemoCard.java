package com.fix.fixnow.model;

/** Only these fictional payment methods can be submitted or saved. */
public enum DemoCard {
    VISA("Visa", "4242 4242 4242 4242"),
    MASTERCARD("Mastercard", "5555 5555 5555 4444");

    private final String brand;
    private final String sample;

    DemoCard(String brand, String sample) {
        this.brand = brand;
        this.sample = sample;
    }

    public String getBrand() { return brand; }
    public String getSample() { return sample; }
    public String getLabel() { return brand + " •••• " + sample.substring(sample.length() - 4); }
}
