package com.example.gcjweighttracker;

import org.junit.Test;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class WeightServiceTest {
    @Test public void rejectsInvalidInputAndReadsDecimalPounds() {
        for (String value : Arrays.asList("", "abc", "-1", "0", "NaN", "Infinity", "1.25", "9999999999")) {
            assertThrows(IllegalArgumentException.class, () -> WeightService.parseWeight(value));
        }
        assertEquals(1925, WeightService.parseWeight(" 192,5 "));
    }

    @Test public void summarizesEmptySingleAndIrregularReadings() {
        LocalDate day = LocalDate.of(2026, 11, 22);
        WeightService.Entry latest = new WeightService.Entry(day, 1920);
        assertTrue(WeightService.summary(Collections.emptyList(), 1900).contains("No entries"));
        assertTrue(WeightService.summary(Collections.singletonList(latest), 1900).contains("2.0 lb above goal"));
        assertTrue(WeightService.summary(Collections.singletonList(latest), 1940).contains("2.0 lb below goal"));
        assertTrue(WeightService.summary(Collections.singletonList(latest), 1920).contains("at goal"));
        WeightService.Entry earlier = new WeightService.Entry(day.minusDays(4), 1940);
        assertTrue(WeightService.summary(Arrays.asList(latest, earlier), 1900).contains("-0.50 lb/day over 4 days"));
    }
}
