package com.fix.fixnow.dto;

public class AnalyticsDay {
    private final String label;
    private final long views;
    private final long visitors;

    public AnalyticsDay(String label, long views, long visitors) {
        this.label = label;
        this.views = views;
        this.visitors = visitors;
    }

    public String getLabel() { return label; }
    public long getViews() { return views; }
    public long getVisitors() { return visitors; }
}
