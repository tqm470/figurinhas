package io.github.tqm470.daily;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** Add / edit dialog for a task and its repeat rule, plus the delete choices. */
final class TaskEditor {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy");
    private static final String[] REPEAT = {"Doesn't repeat", "Daily", "Weekly", "Monthly"};
    private static final String[] UNIT = {"", "day(s)", "week(s)", "month(s)"};
    private static final String[] DAY_LETTER = {"M", "T", "W", "T", "F", "S", "S"};

    private final MainActivity a;
    private final Store.Task task;  // null when adding
    private long start, end;
    private int weekdays;
    private boolean monthDayTouched;

    private EditText title, note, interval, monthDay;
    private TextView startButton, endButton, unit;
    private Spinner repeat;
    private LinearLayout everyRow, weekRow, monthRow;

    private TaskEditor(MainActivity a, Store.Task task) {
        this.a = a;
        this.task = task;
        start = task != null ? task.start : a.day;
        end = task != null ? task.end : Store.NO_END;
        weekdays = task != null ? task.weekMask() : 1 << Store.weekday(start);
    }

    static void show(MainActivity a, Store.Task task) {
        new TaskEditor(a, task).open();
    }

    private void open() {
        ScrollView scroll = new ScrollView(a);
        LinearLayout c = Ui.column(a);
        c.setPadding(Ui.dp(a, 22), Ui.dp(a, 8), Ui.dp(a, 22), 0);
        scroll.addView(c);

        title = new EditText(a);
        title.setHint("What needs doing?");
        title.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        title.setText(task != null ? task.title : "");
        c.addView(title, Ui.fill());

        note = new EditText(a);
        note.setHint("Notes (optional)");
        note.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        note.setText(task != null ? task.note : "");
        c.addView(note, Ui.fill());

        startButton = dateButton(v -> pickStart());
        c.addView(labeled("Starts", startButton), Ui.margins(Ui.fill(), a, 0, 12, 0, 0));

        repeat = new Spinner(a);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(a, android.R.layout.simple_spinner_item, REPEAT);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        repeat.setAdapter(adapter);
        repeat.setSelection(task != null ? task.repeat : Store.ONCE);
        c.addView(labeled("Repeat", repeat), Ui.margins(Ui.fill(), a, 0, 4, 0, 0));

        // "Every [n] day(s)/week(s)/month(s)"
        everyRow = Ui.row(a);
        everyRow.addView(Ui.text(a, "Every", 15, R.color.text, null));
        interval = number(task != null ? task.interval : 1);
        everyRow.addView(interval, Ui.margins(new LinearLayout.LayoutParams(Ui.dp(a, 64), -2), a, 8, 0, 8, 0));
        unit = Ui.text(a, "", 15, R.color.text, null);
        everyRow.addView(unit);
        c.addView(everyRow, Ui.margins(Ui.fill(), a, 0, 4, 0, 0));

        weekRow = Ui.row(a);
        for (int i = 0; i < 7; i++) {
            int bit = 1 << i;
            TextView t = Ui.text(a, DAY_LETTER[i], 14, R.color.text, Ui.MEDIUM);
            t.setGravity(Gravity.CENTER);
            t.setContentDescription(Store.DAY_SHORT[i]);
            styleDay(t, (weekdays & bit) != 0);
            t.setOnClickListener(v -> {
                weekdays ^= bit;
                if (weekdays == 0) weekdays = bit;  // keep at least one day
                styleDay(t, (weekdays & bit) != 0);
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(a, 38), 1);
            p.setMargins(Ui.dp(a, 2), 0, Ui.dp(a, 2), 0);
            weekRow.addView(t, p);
        }
        c.addView(weekRow, Ui.margins(Ui.fill(), a, 0, 8, 0, 0));

        monthRow = Ui.row(a);
        monthRow.addView(Ui.text(a, "On day", 15, R.color.text, null));
        monthDay = number(task != null ? task.monthDay : LocalDate.ofEpochDay(start).getDayOfMonth());
        monthDay.setOnFocusChangeListener((v, f) -> monthDayTouched = true);
        monthRow.addView(monthDay, Ui.margins(new LinearLayout.LayoutParams(Ui.dp(a, 64), -2), a, 8, 0, 8, 0));
        monthRow.addView(Ui.text(a, "of the month", 15, R.color.text, null));
        c.addView(monthRow, Ui.margins(Ui.fill(), a, 0, 4, 0, 0));

        endButton = dateButton(v -> pickEnd());
        View endRow = labeled("Ends", endButton);
        c.addView(endRow, Ui.margins(Ui.fill(), a, 0, 8, 0, 8));

        repeat.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                int r = pos;
                everyRow.setVisibility(r == Store.ONCE ? View.GONE : View.VISIBLE);
                unit.setText(UNIT[r]);
                weekRow.setVisibility(r == Store.WEEKLY ? View.VISIBLE : View.GONE);
                monthRow.setVisibility(r == Store.MONTHLY ? View.VISIBLE : View.GONE);
                endRow.setVisibility(r == Store.ONCE ? View.GONE : View.VISIBLE);
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        refreshDates();

        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle(task == null ? "New task" : "Edit task")
                .setView(scroll)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null);
        if (task != null) b.setNeutralButton("Delete", null);
        AlertDialog d = b.create();
        d.setOnShowListener(x -> {
            d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (save()) d.dismiss();
            });
            if (task != null) {
                d.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v ->
                        confirmDelete(a, task, d::dismiss));
            }
        });
        if (task == null) {
            d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            title.requestFocus();
        }
        d.show();
    }

    private boolean save() {
        String name = title.getText().toString().trim();
        if (name.isEmpty()) {
            title.setError("Give the task a name");
            return false;
        }
        Store.Task t = task != null ? task : a.store.newTask();
        t.title = name;
        t.note = note.getText().toString().trim();
        t.start = start;
        t.repeat = repeat.getSelectedItemPosition();
        t.interval = clamp(parse(interval, 1), 1, 999);
        t.weekdays = weekdays;
        t.monthDay = clamp(parse(monthDay, LocalDate.ofEpochDay(start).getDayOfMonth()), 1, 31);
        t.end = t.repeat == Store.ONCE ? Store.NO_END : Math.max(end, start);
        a.changed();
        return true;
    }

    /** Delete choices for a task as seen on the day currently on screen. */
    static void confirmDelete(MainActivity a, Store.Task t, Runnable after) {
        long day = a.day;
        Runnable done = () -> {
            a.changed();
            if (after != null) after.run();
        };
        if (t.repeat == Store.ONCE || !t.occursOn(day)) {
            new AlertDialog.Builder(a)
                    .setMessage("Delete “" + t.title + "”?")
                    .setPositiveButton("Delete", (x, y) -> {
                        a.store.tasks.remove(t);
                        done.run();
                    })
                    .setNegativeButton("Cancel", null).show();
            return;
        }
        String[] choices = {
                "Only on " + LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEE, MMM d")),
                "This day and all later ones",
                "Every day (delete the task)",
        };
        new AlertDialog.Builder(a)
                .setTitle("Delete “" + t.title + "”")
                .setItems(choices, (x, which) -> {
                    if (which == 0) {
                        t.skipped.add(day);
                    } else if (which == 1 && day > t.start) {
                        t.end = day - 1;
                        t.done.tailSet(day).clear();
                        t.skipped.tailSet(day).clear();
                    } else {
                        a.store.tasks.remove(t);
                    }
                    done.run();
                })
                .setNegativeButton("Cancel", null).show();
    }

    // ---- Pieces ------------------------------------------------------------------------------

    private void pickStart() {
        LocalDate d = LocalDate.ofEpochDay(start);
        new DatePickerDialog(a, (v, y, m, dom) -> {
            start = LocalDate.of(y, m + 1, dom).toEpochDay();
            if (!monthDayTouched) monthDay.setText(String.valueOf(dom));
            if (task == null && Integer.bitCount(weekdays) == 1) weekdays = 1 << Store.weekday(start);
            refreshWeekRow();
            refreshDates();
        }, d.getYear(), d.getMonthValue() - 1, d.getDayOfMonth()).show();
    }

    private void pickEnd() {
        LocalDate d = LocalDate.ofEpochDay(end == Store.NO_END ? Math.max(start, a.day) : end);
        DatePickerDialog p = new DatePickerDialog(a, (v, y, m, dom) -> {
            end = Math.max(start, LocalDate.of(y, m + 1, dom).toEpochDay());
            refreshDates();
        }, d.getYear(), d.getMonthValue() - 1, d.getDayOfMonth());
        p.getDatePicker().setMinDate(LocalDate.ofEpochDay(start).atStartOfDay()
                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
        p.setButton(DialogInterface.BUTTON_NEUTRAL, "Never", (x, y) -> {
            end = Store.NO_END;
            refreshDates();
        });
        p.show();
    }

    private void refreshDates() {
        startButton.setText(LocalDate.ofEpochDay(start).format(FMT));
        endButton.setText(end == Store.NO_END ? "Never" : LocalDate.ofEpochDay(end).format(FMT));
    }

    private void refreshWeekRow() {
        for (int i = 0; i < 7; i++) styleDay((TextView) weekRow.getChildAt(i), (weekdays & (1 << i)) != 0);
    }

    private void styleDay(TextView t, boolean on) {
        t.setBackground(Ui.pressable(a, on ? R.color.accent : R.color.accent_soft, 19));
        t.setTextColor(Ui.color(a, on ? R.color.on_accent : R.color.accent));
    }

    private TextView dateButton(View.OnClickListener click) {
        TextView t = Ui.text(a, "", 15, R.color.accent, Ui.MEDIUM);
        t.setBackground(Ui.pressable(a, 0, 10));
        t.setPadding(Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10));
        t.setOnClickListener(click);
        return t;
    }

    private View labeled(String label, View v) {
        LinearLayout row = Ui.row(a);
        TextView l = Ui.text(a, label, 15, R.color.text2, null);
        row.addView(l, new LinearLayout.LayoutParams(Ui.dp(a, 72), -2));
        row.addView(v, Ui.weight(1));
        return row;
    }

    private EditText number(int value) {
        EditText e = new EditText(a);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setGravity(Gravity.CENTER);
        e.setText(String.valueOf(value));
        e.setSelectAllOnFocus(true);
        return e;
    }

    private static int parse(EditText e, int fallback) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
