package io.github.tqm470.daily;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The whole app model: tasks with repeat rules, plus a free-form board (text + photos) per day.
 * Pure Java with no Android classes, so it is unit-tested on the JVM.
 *
 * Days are {@link LocalDate#toEpochDay()} values. Everything lives in one small text file.
 */
final class Store {

    static final int ONCE = 0;     // only on the start day
    static final int DAYS = 1;     // every `interval` days
    static final int WEEKLY = 2;   // on the days in `weekdays`, every `interval` weeks
    static final int MONTHLY = 3;  // on `monthDay` (or the month's last day), every `interval` months

    static final long NO_END = Long.MAX_VALUE;

    static final class Task {
        int id;
        long start;
        long end = NO_END;  // last day it may occur, inclusive
        int repeat = ONCE;
        int interval = 1;
        int weekdays;       // bit 0 = Monday ... bit 6 = Sunday; 0 means the start day's weekday
        int monthDay = 1;
        String title = "";
        String note = "";
        final TreeSet<Long> skipped = new TreeSet<>();
        final TreeSet<Long> done = new TreeSet<>();

        boolean occursOn(long day) {
            if (day < start || day > end || skipped.contains(day)) return false;
            int n = Math.max(1, interval);
            switch (repeat) {
                case DAYS:
                    return (day - start) % n == 0;
                case WEEKLY: {
                    if ((weekMask() & (1 << weekday(day))) == 0) return false;
                    long weeks = ((day - weekday(day)) - (start - weekday(start))) / 7;
                    return weeks % n == 0;
                }
                case MONTHLY: {
                    LocalDate d = LocalDate.ofEpochDay(day), s = LocalDate.ofEpochDay(start);
                    int months = (d.getYear() - s.getYear()) * 12 + d.getMonthValue() - s.getMonthValue();
                    return months % n == 0 && d.getDayOfMonth() == Math.min(monthDay, d.lengthOfMonth());
                }
                default:
                    return day == start;
            }
        }

        int weekMask() {
            return (weekdays & 0x7F) != 0 ? weekdays & 0x7F : 1 << weekday(start);
        }

        boolean isDone(long day) {
            return done.contains(day);
        }

        /** Short description of the repeat rule, e.g. "Every day", "Mon, Thu". Empty for one-off tasks. */
        String repeatLabel() {
            int n = Math.max(1, interval);
            switch (repeat) {
                case DAYS:
                    return n == 1 ? "Every day" : "Every " + n + " days";
                case WEEKLY: {
                    int mask = weekMask();
                    String days;
                    if (mask == 0x7F) days = "every day";
                    else if (mask == 0x1F) days = "weekdays";
                    else if (mask == 0x60) days = "weekends";
                    else {
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < 7; i++) {
                            if ((mask & (1 << i)) == 0) continue;
                            if (sb.length() > 0) sb.append(", ");
                            sb.append(DAY_SHORT[i]);
                        }
                        days = sb.toString();
                    }
                    if (n > 1) return "Every " + n + " weeks: " + days;
                    return Character.toUpperCase(days.charAt(0)) + days.substring(1);
                }
                case MONTHLY:
                    return (n == 1 ? "Monthly" : "Every " + n + " months") + " on the " + ordinal(monthDay);
                default:
                    return "";
            }
        }
    }

    static final class Board {
        String text = "";
        final ArrayList<String> images = new ArrayList<>();  // file names inside the images folder

        boolean isEmpty() {
            return text.isEmpty() && images.isEmpty();
        }
    }

    static final String[] DAY_SHORT = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};

    /** 0 = Monday ... 6 = Sunday. 1970-01-01 was a Thursday. */
    static int weekday(long day) {
        return (int) Math.floorMod(day + 3, 7L);
    }

    static String ordinal(int n) {
        String suffix = "th";
        if (n % 100 < 11 || n % 100 > 13) {
            if (n % 10 == 1) suffix = "st";
            else if (n % 10 == 2) suffix = "nd";
            else if (n % 10 == 3) suffix = "rd";
        }
        return n + suffix;
    }

    final ArrayList<Task> tasks = new ArrayList<>();      // in creation order
    final TreeMap<Long, Board> boards = new TreeMap<>();
    int nextId = 1;

    final File dir;
    final File imagesDir;

    Store(File dir) {
        this.dir = dir;
        this.imagesDir = new File(dir, "images");
    }

    // ---- Queries and edits -------------------------------------------------------------------

    List<Task> tasksOn(long day) {
        ArrayList<Task> out = new ArrayList<>();
        for (Task t : tasks) if (t.occursOn(day)) out.add(t);
        return out;
    }

    Task find(int id) {
        for (Task t : tasks) if (t.id == id) return t;
        return null;
    }

    Task newTask() {
        Task t = new Task();
        t.id = nextId++;
        tasks.add(t);
        return t;
    }

    void setDone(Task t, long day, boolean done) {
        if (done) t.done.add(day);
        else t.done.remove(day);
    }

    Board board(long day) {
        Board b = boards.get(day);
        return b != null ? b : new Board();
    }

    Board boardForEdit(long day) {
        return boards.computeIfAbsent(day, d -> new Board());
    }

    File imageFile(String name) {
        return new File(imagesDir, name);
    }

    /** Copies a picture into the images folder. Returns its file name; does not attach it to a day. */
    String importImage(long day, InputStream in) throws IOException {
        imagesDir.mkdirs();
        String name;
        File f;
        synchronized (this) {
            do {
                name = day + "_" + Long.toString(System.nanoTime(), 36) + ".img";
                f = imageFile(name);
            } while (f.exists());
        }
        try (FileOutputStream out = new FileOutputStream(f)) {
            byte[] buf = new byte[1 << 16];
            long total = 0;
            for (int n; (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                total += n;
            }
            if (total == 0) throw new IOException("empty image");
            out.getFD().sync();
        } catch (IOException e) {
            f.delete();
            throw e;
        }
        return name;
    }

    void removeImage(long day, String name) {
        Board b = boards.get(day);
        if (b != null && b.images.remove(name)) imageFile(name).delete();
    }

    // ---- Storage -----------------------------------------------------------------------------
    //
    //   D1                                      format version
    //   N <nextId>
    //   T <id> <start> <end> <repeat> <interval> <weekdays> <monthDay>
    //   t <title>          n <note>             (escaped: \\ and \n)
    //   s <day> <day>...   d <day> <day>...     skipped / done days
    //   B <day>
    //   x <text>           i <image file name>

    String serialize() {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("D1\nN ").append(nextId).append('\n');
        for (Task t : tasks) {
            sb.append("T ").append(t.id).append(' ').append(t.start).append(' ').append(t.end)
                    .append(' ').append(t.repeat).append(' ').append(t.interval).append(' ')
                    .append(t.weekdays).append(' ').append(t.monthDay).append('\n');
            sb.append("t ").append(escape(t.title)).append('\n');
            if (!t.note.isEmpty()) sb.append("n ").append(escape(t.note)).append('\n');
            appendDays(sb, 's', t.skipped);
            appendDays(sb, 'd', t.done);
        }
        for (var e : boards.entrySet()) {
            Board b = e.getValue();
            if (b.isEmpty()) continue;
            sb.append("B ").append(e.getKey()).append('\n');
            if (!b.text.isEmpty()) sb.append("x ").append(escape(b.text)).append('\n');
            for (String img : b.images) sb.append("i ").append(img).append('\n');
        }
        return sb.toString();
    }

    void parse(String text) {
        tasks.clear();
        boards.clear();
        nextId = 1;
        Task task = null;
        Board board = null;
        for (String line : text.split("\n")) {
            if (line.length() < 2) continue;
            String rest = line.substring(2);
            try {
                switch (line.charAt(0)) {
                    case 'N':
                        nextId = Math.max(nextId, Integer.parseInt(rest.trim()));
                        break;
                    case 'T': {
                        String[] p = rest.trim().split(" ");
                        task = new Task();
                        task.id = Integer.parseInt(p[0]);
                        task.start = Long.parseLong(p[1]);
                        task.end = Long.parseLong(p[2]);
                        task.repeat = Integer.parseInt(p[3]);
                        task.interval = Integer.parseInt(p[4]);
                        task.weekdays = Integer.parseInt(p[5]);
                        task.monthDay = Integer.parseInt(p[6]);
                        tasks.add(task);
                        nextId = Math.max(nextId, task.id + 1);
                        board = null;
                        break;
                    }
                    case 't': if (task != null) task.title = unescape(rest); break;
                    case 'n': if (task != null) task.note = unescape(rest); break;
                    case 's': if (task != null) parseDays(rest, task.skipped); break;
                    case 'd': if (task != null) parseDays(rest, task.done); break;
                    case 'B':
                        board = boardForEdit(Long.parseLong(rest.trim()));
                        task = null;
                        break;
                    case 'x': if (board != null) board.text = unescape(rest); break;
                    case 'i': if (board != null) board.images.add(rest); break;
                    default: break;
                }
            } catch (RuntimeException e) {
                // A damaged line is skipped; everything else still loads.
                if (line.charAt(0) == 'T') task = null;
                if (line.charAt(0) == 'B') board = null;
            }
        }
        tasks.sort((a, b) -> Integer.compare(a.id, b.id));
    }

    void load() {
        File f = new File(dir, "data.txt");
        if (!f.isFile()) return;
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream((int) f.length());
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) bytes.write(buf, 0, n);
            parse(bytes.toString("UTF-8"));
        } catch (IOException ignored) {
            // Unreadable file: start empty rather than crash. The file itself is left untouched.
        }
    }

    /** Writes a {@link #serialize()} snapshot atomically: temp file, fsync, rename. */
    void write(String data) throws IOException {
        dir.mkdirs();
        File tmp = new File(dir, "data.tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        if (!tmp.renameTo(new File(dir, "data.txt"))) throw new IOException("rename failed");
    }

    static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') sb.append("\\\\");
            else if (c == '\n') sb.append("\\n");
            else if (c != '\r') sb.append(c);
        }
        return sb.toString();
    }

    static String unescape(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                sb.append(next == 'n' ? '\n' : next);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static void appendDays(StringBuilder sb, char tag, TreeSet<Long> days) {
        if (days.isEmpty()) return;
        sb.append(tag);
        for (long d : days) sb.append(' ').append(d);
        sb.append('\n');
    }

    private static void parseDays(String s, TreeSet<Long> into) {
        for (String p : s.trim().split(" ")) if (!p.isEmpty()) into.add(Long.parseLong(p));
    }
}
