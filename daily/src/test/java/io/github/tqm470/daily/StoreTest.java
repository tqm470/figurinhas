package io.github.tqm470.daily;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;

import org.junit.Test;

public class StoreTest {

    private static long d(int y, int m, int day) {
        return LocalDate.of(y, m, day).toEpochDay();
    }

    private static Store.Task task(int repeat, long start) {
        Store.Task t = new Store.Task();
        t.repeat = repeat;
        t.start = start;
        return t;
    }

    @Test
    public void weekdayMatchesJavaTime() {
        for (long day = d(1969, 12, 1); day < d(2031, 1, 1); day += 13) {
            assertEquals(LocalDate.ofEpochDay(day).getDayOfWeek().getValue() - 1, Store.weekday(day));
        }
    }

    @Test
    public void onceOnlyOnStartDay() {
        Store.Task t = task(Store.ONCE, d(2026, 12, 2));
        assertTrue(t.occursOn(d(2026, 12, 2)));
        assertFalse(t.occursOn(d(2026, 12, 3)));
        assertFalse(t.occursOn(d(2026, 12, 1)));
        assertEquals("", t.repeatLabel());
    }

    @Test
    public void everyNDaysWithEndAndSkips() {
        Store.Task t = task(Store.DAYS, d(2026, 12, 2));
        t.interval = 3;
        t.end = d(2026, 12, 14);
        t.skipped.add(d(2026, 12, 8));
        assertTrue(t.occursOn(d(2026, 12, 2)));
        assertFalse(t.occursOn(d(2026, 12, 3)));
        assertTrue(t.occursOn(d(2026, 12, 5)));
        assertFalse(t.occursOn(d(2026, 12, 8)));  // skipped
        assertTrue(t.occursOn(d(2026, 12, 11)));
        assertTrue(t.occursOn(d(2026, 12, 14)));
        assertFalse(t.occursOn(d(2026, 12, 17)));  // past the end
        assertFalse(t.occursOn(d(2026, 11, 29)));  // before the start
        assertEquals("Every 3 days", t.repeatLabel());
        t.interval = 1;
        assertEquals("Every day", t.repeatLabel());
    }

    @Test
    public void weeklyOnChosenDaysEveryOtherWeek() {
        // 2026-12-02 is a Wednesday.
        Store.Task t = task(Store.WEEKLY, d(2026, 12, 2));
        t.weekdays = 0b0010101;  // Mon, Wed, Fri
        t.interval = 2;
        assertFalse(t.occursOn(d(2026, 11, 30)));  // Monday before the start
        assertTrue(t.occursOn(d(2026, 12, 2)));
        assertFalse(t.occursOn(d(2026, 12, 3)));   // Thursday
        assertTrue(t.occursOn(d(2026, 12, 4)));
        assertFalse(t.occursOn(d(2026, 12, 7)));   // off week
        assertFalse(t.occursOn(d(2026, 12, 9)));
        assertTrue(t.occursOn(d(2026, 12, 14)));   // Monday, on week
        assertTrue(t.occursOn(d(2026, 12, 18)));
        assertEquals("Every 2 weeks: Mon, Wed, Fri", t.repeatLabel());
        t.interval = 1;
        t.weekdays = 0x1F;
        assertEquals("Weekdays", t.repeatLabel());
    }

    @Test
    public void weeklyWithNoDaysUsesStartWeekday() {
        Store.Task t = task(Store.WEEKLY, d(2026, 12, 2));
        assertTrue(t.occursOn(d(2026, 12, 9)));
        assertFalse(t.occursOn(d(2026, 12, 10)));
        assertEquals("Wed", t.repeatLabel());
    }

    @Test
    public void monthlyClampsToShortMonths() {
        Store.Task t = task(Store.MONTHLY, d(2026, 1, 31));
        t.monthDay = 31;
        assertTrue(t.occursOn(d(2026, 1, 31)));
        assertTrue(t.occursOn(d(2026, 2, 28)));
        assertFalse(t.occursOn(d(2026, 3, 30)));
        assertTrue(t.occursOn(d(2026, 3, 31)));
        assertTrue(t.occursOn(d(2026, 4, 30)));
        assertTrue(t.occursOn(d(2028, 2, 29)));
        assertEquals("Monthly on the 31st", t.repeatLabel());

        t.interval = 12;  // yearly
        assertFalse(t.occursOn(d(2026, 2, 28)));
        assertTrue(t.occursOn(d(2027, 1, 31)));
        assertEquals("Every 12 months on the 31st", t.repeatLabel());
    }

    @Test
    public void escapeRoundTrips() {
        String s = "line one\nline \\two\\n not a newline\n\nemoji 🙂";
        assertEquals(s, Store.unescape(Store.escape(s)));
        assertFalse(Store.escape(s).contains("\n"));
    }

    @Test
    public void saveAndLoadRoundTrip() throws Exception {
        File dir = Files.createTempDirectory("daily").toFile();
        Store a = new Store(dir);
        Store.Task t = a.newTask();
        t.title = "Water the plants";
        t.note = "Balcony first\nthen kitchen";
        t.repeat = Store.WEEKLY;
        t.weekdays = 0b1000001;
        t.start = d(2026, 12, 1);
        t.end = d(2027, 6, 1);
        t.skipped.add(d(2026, 12, 7));
        a.setDone(t, d(2026, 12, 1), true);
        Store.Task once = a.newTask();
        once.title = "Dentist";
        once.start = d(2026, 12, 9);
        a.boardForEdit(d(2026, 12, 2)).text = "Random thought\\n with a backslash";
        String img = a.importImage(d(2026, 12, 2), new ByteArrayInputStream(new byte[]{1, 2, 3}));
        a.boardForEdit(d(2026, 12, 2)).images.add(img);
        a.boardForEdit(d(2026, 12, 3));  // empty boards are not written
        a.write(a.serialize());

        Store b = new Store(dir);
        b.load();
        assertEquals(a.serialize(), b.serialize());
        assertEquals(2, b.tasks.size());
        assertEquals("Balcony first\nthen kitchen", b.find(t.id).note);
        assertTrue(b.find(t.id).isDone(d(2026, 12, 1)));
        assertFalse(b.find(t.id).occursOn(d(2026, 12, 7)));
        assertEquals(3, b.nextId);
        assertEquals(1, b.boards.size());
        assertTrue(b.imageFile(img).isFile());

        b.removeImage(d(2026, 12, 2), img);
        assertFalse(b.imageFile(img).exists());
    }

    @Test
    public void damagedLinesAreSkipped() {
        Store s = new Store(new File("unused"));
        s.parse("D1\nN 5\nT 1 2 3\nt orphan\nT 2 0 " + Long.MAX_VALUE + " 1 1 0 1\nt ok\nB x\nx lost\n");
        assertEquals(1, s.tasks.size());
        assertEquals("ok", s.tasks.get(0).title);
        assertEquals(5, s.nextId);
    }
}
