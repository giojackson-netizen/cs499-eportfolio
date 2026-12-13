package com.example.gcjweighttracker;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

final class WeightService {
    static final class Entry {
        final LocalDate date;
        final int tenths;

        Entry(LocalDate date, int tenths) {
            this.date = date;
            this.tenths = tenths;
        }
    }

    // Store integer tenths so a reading displayed as the goal compares exactly.
    static int parseWeight(String input) {
        try {
            String normalized = input.trim().replace(',', '.');
            if (!normalized.matches("[0-9]*[.]?[0-9]+|[0-9]+[.]")) {
                throw new NumberFormatException();
            }
            int value = new BigDecimal(normalized).movePointRight(1).intValueExact();
            if (value > 0) return value;
        } catch (ArithmeticException | NumberFormatException ignored) {
            // Present one consistent correction for all invalid input.
        }
        throw new IllegalArgumentException("Enter positive pounds in increments of 0.1.");
    }

    static String pounds(int tenths) {
        return BigDecimal.valueOf(tenths, 1).toPlainString();
    }

    // Repository supplies one reading per day, newest first.
    static String summary(List<Entry> entries, int goal) {
        if (entries.isEmpty()) return "No entries yet. Add your first weight below.";
        Entry latest = entries.get(0);
        int difference = latest.tenths - goal;
        String position = difference == 0 ? "at goal" : pounds(Math.abs(difference))
                + (difference > 0 ? " lb above goal" : " lb below goal");
        String heading = "Latest: " + pounds(latest.tenths) + " lb • " + position;
        if (entries.size() == 1) return heading + "\nAdd another date to see your trend.";
        Entry prior = entries.get(1);
        long days = latest.date.toEpochDay() - prior.date.toEpochDay();
        double rate = (latest.tenths - prior.tenths) / (10.0 * days);
        return heading + String.format(Locale.US,
                "\nLast two weigh-ins: %+.2f lb/day over %d %s.",
                rate, days, days == 1 ? "day" : "days");
    }
}
