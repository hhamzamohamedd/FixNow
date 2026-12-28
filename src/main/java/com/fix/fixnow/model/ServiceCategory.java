package com.fix.fixnow.model;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The main service categories. Each one matches a technician profession on the sign-up page.
 * Catalog items (for example "Faucet") belong to one of these categories.
 */
public enum ServiceCategory {
    PLUMBING("Plumbing", "plumb\\w*|faucets?|fucets?|taps?|sinks?|drains?|pipes?|toilets?|leaks?"),
    ELECTRICITY("Electricity", "electric\\w*|lights?|lighting|sockets?|switch(es)?|wiring"),
    AC_REPAIR("AC Repair", "ac|air condition\\w*|cooling"),
    LOCKSMITH("Locksmith", "lock\\w*|unlock\\w*|keys?"),
    APPLIANCE("Appliance Repair", "appliances?|fridges?|refrigerators?|washers?|washing machines?|dishwashers?|ovens?"),
    GENERAL("General Maintenance", "general");

    private final String label;
    private final Pattern words;

    ServiceCategory(String label, String words) {
        this.label = label;
        this.words = Pattern.compile("\\b(" + words + ")\\b");
    }

    public String getLabel() {
        return label;
    }

    /** Understands codes ("AC_REPAIR"), labels ("AC Repair") and common words ("faucet"). */
    public static Optional<ServiceCategory> find(String value) {
        if (value == null) return Optional.empty();
        String text = value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
        for (ServiceCategory category : values()) {
            if (text.equals(category.name().toLowerCase(Locale.ROOT).replace('_', ' '))
                    || text.equals(category.label.toLowerCase(Locale.ROOT))) return Optional.of(category);
        }
        // Order matters: "AC leak" is an AC job, "washing machine drain" is an appliance job.
        for (ServiceCategory category : new ServiceCategory[]{GENERAL, AC_REPAIR, APPLIANCE, LOCKSMITH, ELECTRICITY, PLUMBING}) {
            if (category.words.matcher(text).find()) return Optional.of(category);
        }
        return Optional.empty();
    }

    /** The code to store or group by. Unrecognised text counts as general maintenance. */
    public static String codeOf(String value) {
        return find(value).orElse(GENERAL).name();
    }
}
