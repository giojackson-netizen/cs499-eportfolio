package com.example.gcjweighttracker;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.time.LocalDate;
import java.util.UUID;
import static org.junit.Assert.*;

public class TrackerRepositoryTest {
    @Test public void correctsDailyEntryAndKeepsAccountsSeparateAfterReopening() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = UUID.randomUUID().toString();
        char[] password = "Example123".toCharArray();
        LocalDate today = LocalDate.now();
        try (TrackerRepository a = new TrackerRepository(context)) {
            a.authenticate(name, password, true);
            a.saveGoal(1900);
            a.save(today, 1930);
            a.save(today, 1920);
            a.signOut();
            assertThrows(IllegalStateException.class, a::history);
        }
        try (TrackerRepository b = new TrackerRepository(context)) {
            assertThrows(IllegalArgumentException.class, () -> b.authenticate(name, "wrong".toCharArray(), false));
            b.authenticate(name + "-other", password, true);
            assertTrue(b.history().isEmpty());
            b.delete(today);
            b.saveGoal(1780);
            b.authenticate(name, password, false);
            assertEquals(1900, b.goal());
            assertEquals(1, b.history().size());
            assertEquals(1920, b.history().get(0).tenths);
            b.delete(today);
            assertTrue(b.history().isEmpty());
        }
    }
}
