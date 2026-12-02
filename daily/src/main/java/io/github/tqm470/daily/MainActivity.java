package io.github.tqm470.daily;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {

    private static final int REQ_PICK = 1;
    private static final int REQ_CAMERA = 2;

    Store store;
    long day;    // the day on screen
    long today;

    private final Handler main = new Handler(Looper.getMainLooper());
    /** Disk writes and photo copies, in order, off the main thread. */
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Runnable saveSoon = this::save;
    private long pendingDay;  // the day a photo picker / camera result belongs to

    private TextView title, subtitle, todayButton;
    private LinearLayout week, taskList, photos;
    private TextView taskCount;
    private EditText boardText;
    private ScrollView scroll;
    private boolean binding;  // true while the UI is being filled in, so edits are not echoed back

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(getFilesDir());
        store.load();
        today = LocalDate.now().toEpochDay();
        day = saved != null ? saved.getLong("day", today) : today;
        pendingDay = saved != null ? saved.getLong("pendingDay", day) : day;

        drawEdgeToEdge();
        setContentView(buildUi());
        render();
        if (saved == null) handleShare(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleShare(intent);
    }

    /** Photos shared from another app go onto the board of the day on screen. */
    @SuppressWarnings("deprecation")
    private void handleShare(Intent intent) {
        if (intent == null) return;
        ArrayList<Uri> uris = new ArrayList<>();
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            Uri u = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) uris.add(u);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
            ArrayList<Uri> list = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (list != null) uris.addAll(list);
        }
        if (uris.isEmpty()) return;
        setIntent(new Intent(Intent.ACTION_MAIN));  // don't import again on recreation
        importPhotos(day, uris, false);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("day", day);
        out.putLong("pendingDay", pendingDay);
    }

    @Override
    protected void onResume() {
        super.onResume();
        long now = LocalDate.now().toEpochDay();
        if (now != today) {  // the date changed while the app was in the background
            if (day == today) day = now;
            today = now;
            render();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(saveSoon);
        save();
    }

    /** Snapshot on the main thread, write on the IO thread. */
    void save() {
        String data = store.serialize();
        io.execute(() -> {
            try {
                store.write(data);
            } catch (Exception e) {
                main.post(() -> toast("Couldn't save: " + e.getMessage()));
            }
        });
    }

    void changed() {
        save();
        renderTasks();
        renderWeek();
    }

    // ---- Layout ------------------------------------------------------------------------------

    @SuppressWarnings("deprecation")
    private void drawEdgeToEdge() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        } else {
            View d = w.getDecorView();
            d.setSystemUiVisibility(d.getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    private View buildUi() {
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.color(this, R.color.bg));
        Ui.padForInsets(root);

        // Header: date (tap for a calendar), Today, previous/next day, all tasks.
        LinearLayout header = Ui.row(this);
        header.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 4), 0);
        LinearLayout titleBox = Ui.column(this);
        titleBox.setBackground(Ui.pressable(this, 0, 12));
        titleBox.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        titleBox.setOnClickListener(v -> pickDay());
        title = Ui.text(this, "", 21, R.color.text, Ui.MEDIUM);
        subtitle = Ui.text(this, "", 13, R.color.text2, null);
        titleBox.addView(title);
        titleBox.addView(subtitle);
        header.addView(titleBox, Ui.weight(1));
        todayButton = Ui.pill(this, "Today", false, v -> setDay(today));
        header.addView(todayButton, Ui.margins(Ui.wrap(), this, 0, 0, 4, 0));
        header.addView(Ui.icon(this, "‹", "Previous day", v -> setDay(day - 1)));
        header.addView(Ui.icon(this, "›", "Next day", v -> setDay(day + 1)));
        header.addView(Ui.icon(this, "☰", "All tasks", v -> showAllTasks()));
        root.addView(header, Ui.fill());

        week = Ui.row(this);
        week.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        root.addView(week, Ui.fill());

        View divider = new View(this);
        divider.setBackgroundColor(Ui.color(this, R.color.line));
        root.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = Ui.column(this);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 32));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // Tasks
        LinearLayout tasksHeader = Ui.row(this);
        tasksHeader.addView(Ui.text(this, "Tasks", 18, R.color.text, Ui.MEDIUM));
        taskCount = Ui.text(this, "", 14, R.color.text2, null);
        tasksHeader.addView(taskCount, Ui.margins(Ui.weight(1), this, 8, 0, 0, 0));
        tasksHeader.addView(Ui.pill(this, "+ Add", true, v -> TaskEditor.show(this, null)));
        content.addView(tasksHeader, Ui.fill());
        taskList = Ui.column(this);
        content.addView(taskList, Ui.margins(Ui.fill(), this, 0, 8, 0, 0));

        // Board: free text + photos
        content.addView(Ui.text(this, "Board", 18, R.color.text, Ui.MEDIUM), Ui.margins(Ui.fill(), this, 0, 24, 0, 8));
        boardText = new EditText(this);
        boardText.setHint("Write anything…");
        boardText.setGravity(Gravity.TOP | Gravity.START);
        boardText.setMinLines(5);
        boardText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        boardText.setTextColor(Ui.color(this, R.color.text));
        boardText.setHintTextColor(Ui.color(this, R.color.text2));
        boardText.setBackground(Ui.round(this, R.color.surface, 14));
        boardText.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        boardText.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (binding) return;
                Store.Board b = store.boardForEdit(day);
                b.text = s.toString();
                if (b.isEmpty()) store.boards.remove(day);
                main.removeCallbacks(saveSoon);
                main.postDelayed(saveSoon, 800);
            }
        });
        content.addView(boardText, Ui.fill());

        photos = Ui.column(this);
        content.addView(photos, Ui.margins(Ui.fill(), this, 0, 10, 0, 0));
        LinearLayout photoButtons = Ui.row(this);
        photoButtons.addView(Ui.pill(this, "+ Photos", false, v -> pickPhotos()));
        photoButtons.addView(Ui.pill(this, "+ Camera", false, v -> takePhoto()), Ui.margins(Ui.wrap(), this, 8, 0, 0, 0));
        content.addView(photoButtons, Ui.margins(Ui.fill(), this, 0, 10, 0, 0));

        return root;
    }

    // Swipe left/right anywhere (except inside the board text) to move between days: a quick,
    // mostly horizontal stroke of at least 80dp. Judged on distance and time rather than fling
    // velocity, so it also works when touch events arrive coarsely.
    private float downX, downY;
    private long downTime;
    private boolean swipeable;

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = ev.getRawX();
                downY = ev.getRawY();
                downTime = ev.getEventTime();
                int[] at = new int[2];
                boardText.getLocationOnScreen(at);
                swipeable = !(downX >= at[0] && downX < at[0] + boardText.getWidth()
                        && downY >= at[1] && downY < at[1] + boardText.getHeight());
                break;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                swipeable = false;
                break;
            case MotionEvent.ACTION_UP: {
                float dx = ev.getRawX() - downX, dy = ev.getRawY() - downY;
                if (swipeable && ev.getEventTime() - downTime < 700 && Math.abs(dx) >= Ui.dp(this, 80)
                        && Math.abs(dx) > 2 * Math.abs(dy)) {
                    // Cancel the gesture for the views below so it can't also count as a tap.
                    MotionEvent cancel = MotionEvent.obtain(ev);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    setDay(day + (dx < 0 ? 1 : -1));
                    return true;
                }
                break;
            }
            default:
                break;
        }
        return super.dispatchTouchEvent(ev);
    }

    // ---- Rendering ---------------------------------------------------------------------------

    void setDay(long d) {
        if (d == day) return;
        day = d;
        render();
        scroll.scrollTo(0, 0);
    }

    void render() {
        LocalDate date = LocalDate.ofEpochDay(day);
        title.setText(date.format(DateTimeFormatter.ofPattern(
                date.getYear() == LocalDate.now().getYear() ? "EEEE, MMM d" : "EEE, MMM d, yyyy")));
        long diff = day - today;
        subtitle.setText(diff == 0 ? "Today" : diff == 1 ? "Tomorrow" : diff == -1 ? "Yesterday"
                : diff > 0 ? "In " + diff + " days" : -diff + " days ago");
        todayButton.setVisibility(diff == 0 ? View.GONE : View.VISIBLE);
        renderWeek();
        renderTasks();
        renderBoard();
    }

    private void renderWeek() {
        week.removeAllViews();
        long monday = day - Store.weekday(day);
        for (int i = 0; i < 7; i++) {
            long d = monday + i;
            boolean selected = d == day;
            LinearLayout cell = Ui.column(this);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            cell.setBackground(Ui.pressable(this, selected ? R.color.accent : 0, 14));
            cell.setOnClickListener(v -> setDay(d));

            LocalDate date = LocalDate.ofEpochDay(d);
            int fg = selected ? R.color.on_accent : R.color.text2;
            TextView name = Ui.text(this, date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault()), 12, fg, null);
            name.setGravity(Gravity.CENTER);
            cell.addView(name);
            TextView num = Ui.text(this, String.valueOf(date.getDayOfMonth()), 17,
                    selected ? R.color.on_accent : d == today ? R.color.accent : R.color.text, Ui.MEDIUM);
            num.setGravity(Gravity.CENTER);
            cell.addView(num);

            List<Store.Task> tasks = store.tasksOn(d);
            int done = 0;
            for (Store.Task t : tasks) if (t.isDone(d)) done++;
            String status = tasks.isEmpty() ? (store.board(d).isEmpty() ? " " : "•")
                    : done == tasks.size() ? "✓" : done + "/" + tasks.size();
            TextView st = Ui.text(this, status, 11, fg, null);
            st.setGravity(Gravity.CENTER);
            cell.addView(st);

            week.addView(cell, Ui.margins(Ui.weight(1), this, 2, 0, 2, 0));
        }
    }

    private void renderTasks() {
        taskList.removeAllViews();
        List<Store.Task> tasks = store.tasksOn(day);
        int done = 0;
        for (Store.Task t : tasks) if (t.isDone(day)) done++;
        taskCount.setText(tasks.isEmpty() ? "" : done + " of " + tasks.size() + " done");

        if (tasks.isEmpty()) {
            TextView empty = Ui.text(this, "Nothing planned for this day.", 14, R.color.text2, null);
            empty.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), 0, Ui.dp(this, 8));
            taskList.addView(empty);
            return;
        }
        for (Store.Task t : tasks) taskList.addView(taskRow(t), Ui.margins(Ui.fill(), this, 0, 0, 0, 8));
    }

    private View taskRow(Store.Task t) {
        boolean isDone = t.isDone(day);
        LinearLayout row = Ui.row(this);
        row.setBackground(Ui.pressable(this, R.color.surface, 14));
        row.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        row.setMinimumHeight(Ui.dp(this, 52));
        row.setOnClickListener(v -> TaskEditor.show(this, t));
        row.setOnLongClickListener(v -> {
            TaskEditor.confirmDelete(this, t, null);
            return true;
        });

        CheckBox check = new CheckBox(this);
        check.setChecked(isDone);
        check.setContentDescription("Done");
        check.setOnCheckedChangeListener((b, on) -> {
            store.setDone(t, day, on);
            changed();
        });
        row.addView(check);

        LinearLayout texts = Ui.column(this);
        TextView name = Ui.text(this, t.title, 16, isDone ? R.color.text2 : R.color.text, null);
        if (isDone) name.setPaintFlags(name.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        texts.addView(name);
        String label = t.repeatLabel();
        String note = t.note.trim();
        int nl = note.indexOf('\n');
        if (nl >= 0) note = note.substring(0, nl) + " …";
        String meta = label.isEmpty() ? note : note.isEmpty() ? "↻ " + label : "↻ " + label + "  ·  " + note;
        if (!meta.isEmpty()) {
            TextView m = Ui.text(this, meta, 13, R.color.text2, null);
            m.setMaxLines(2);
            texts.addView(m);
        }
        row.addView(texts, Ui.margins(Ui.weight(1), this, 2, 0, 0, 0));
        return row;
    }

    private void renderBoard() {
        main.removeCallbacks(saveSoon);
        Store.Board b = store.board(day);
        binding = true;
        boardText.setText(b.text);
        binding = false;
        renderPhotos(b);
    }

    private void renderPhotos(Store.Board b) {
        photos.removeAllViews();
        int gap = Ui.dp(this, 6);
        int size = (getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 32)) / 3;
        LinearLayout row = null;
        for (int i = 0; i < b.images.size(); i++) {
            if (i % 3 == 0) {
                row = Ui.row(this);
                photos.addView(row, Ui.margins(Ui.fill(), this, 0, 0, 0, 6));
            }
            String name = b.images.get(i);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(Ui.color(this, R.color.line));
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(MainActivity.this, 10));
                }
            });
            iv.setClipToOutline(true);
            iv.setContentDescription("Photo");
            iv.setOnClickListener(v -> showPhoto(name));
            Images.load(iv, store.imageFile(name), size);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, size - gap, 1);
            p.setMargins(i % 3 == 0 ? 0 : gap / 2, 0, i % 3 == 2 ? 0 : gap / 2, 0);
            row.addView(iv, p);
        }
        // Keep the last row's tiles the same size as the others.
        if (row != null) {
            for (int i = b.images.size() % 3; i != 0 && i < 3; i++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, size - gap, 1);
                p.setMargins(gap / 2, 0, gap / 2, 0);
                row.addView(new View(this), p);
            }
        }
    }

    // ---- Navigation dialogs ------------------------------------------------------------------

    private void pickDay() {
        LocalDate d = LocalDate.ofEpochDay(day);
        new DatePickerDialog(this, (v, y, m, dom) -> setDay(LocalDate.of(y, m + 1, dom).toEpochDay()),
                d.getYear(), d.getMonthValue() - 1, d.getDayOfMonth()).show();
    }

    private void showAllTasks() {
        if (store.tasks.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("All tasks").setMessage("No tasks yet.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        ArrayList<Store.Task> list = new ArrayList<>(store.tasks);
        // Repeating tasks first, then one-off tasks by date.
        list.sort((a, b) -> {
            boolean ra = a.repeat != Store.ONCE, rb = b.repeat != Store.ONCE;
            if (ra != rb) return ra ? -1 : 1;
            return ra ? a.title.compareToIgnoreCase(b.title) : Long.compare(a.start, b.start);
        });
        String[] items = new String[list.size()];
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy");
        for (int i = 0; i < items.length; i++) {
            Store.Task t = list.get(i);
            String when = t.repeat == Store.ONCE ? LocalDate.ofEpochDay(t.start).format(fmt) : "↻ " + t.repeatLabel();
            if (t.repeat != Store.ONCE && t.end != Store.NO_END) {
                when += t.end < today ? " (ended)" : " until " + LocalDate.ofEpochDay(t.end).format(fmt);
            }
            items[i] = t.title + "\n" + when;
        }
        new AlertDialog.Builder(this).setTitle("All tasks")
                .setItems(items, (d, which) -> TaskEditor.show(this, list.get(which)))
                .setNegativeButton("Close", null).show();
    }

    // ---- Photos ------------------------------------------------------------------------------

    private void pickPhotos() {
        Intent i;
        if (Build.VERSION.SDK_INT >= 33) {
            i = new Intent(MediaStore.ACTION_PICK_IMAGES);
            i.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, MediaStore.getPickImagesMaxLimit());
        } else {
            i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        }
        pendingDay = day;
        try {
            startActivityForResult(i, REQ_PICK);
        } catch (ActivityNotFoundException e) {
            toast("No photo picker found");
        }
    }

    private void takePhoto() {
        CameraProvider.shotFile(this).delete();
        Uri out = CameraProvider.shotUri(this);
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, out);
        i.setClipData(ClipData.newRawUri("", out));
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        pendingDay = day;
        try {
            startActivityForResult(i, REQ_CAMERA);
        } catch (ActivityNotFoundException e) {
            toast("No camera app found");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK) return;
        long target = pendingDay;
        ArrayList<Uri> uris = new ArrayList<>();
        if (request == REQ_PICK && data != null) {
            ClipData clip = data.getClipData();
            if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
        }
        boolean camera = request == REQ_CAMERA;
        if (!camera && uris.isEmpty()) return;
        importPhotos(target, uris, camera);
    }

    /** Copies the photos (and/or the camera shot) into app storage off the main thread, then attaches them. */
    private void importPhotos(long target, List<Uri> uris, boolean camera) {
        io.execute(() -> {
            ArrayList<String> added = new ArrayList<>();
            int failed = 0;
            if (camera) {
                File shot = CameraProvider.shotFile(this);
                try (InputStream in = new FileInputStream(shot)) {
                    added.add(store.importImage(target, in));
                } catch (Exception e) {
                    failed++;
                }
                shot.delete();
            }
            for (Uri u : uris) {
                try (InputStream in = getContentResolver().openInputStream(u)) {
                    if (in == null) throw new java.io.IOException();
                    added.add(store.importImage(target, in));
                } catch (Exception e) {
                    failed++;
                }
            }
            int failures = failed;
            main.post(() -> {
                if (!added.isEmpty()) {
                    store.boardForEdit(target).images.addAll(added);
                    save();
                    if (target == day) renderPhotos(store.board(day));
                    renderWeek();
                }
                if (failures > 0) toast("Couldn't add " + failures + (failures == 1 ? " photo" : " photos"));
            });
        });
    }

    @SuppressWarnings("deprecation")
    private void showPhoto(String name) {
        long photoDay = day;
        Dialog d = new Dialog(this, android.R.style.Theme_Black_NoTitleBar);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        Ui.padForInsets(frame);

        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription("Photo");
        iv.setOnClickListener(v -> d.dismiss());
        int screen = Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
        Images.load(iv, store.imageFile(name), screen / 2);
        frame.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout bar = Ui.row(this);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(0, 0, 0, Ui.dp(this, 16));
        bar.addView(Ui.pill(this, "Delete", false, v -> new AlertDialog.Builder(this)
                .setMessage("Delete this photo?")
                .setPositiveButton("Delete", (x, y) -> {
                    store.removeImage(photoDay, name);
                    save();
                    renderPhotos(store.board(day));
                    renderWeek();
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null).show()));
        bar.addView(Ui.pill(this, "Close", true, v -> d.dismiss()), Ui.margins(Ui.wrap(), this, 12, 0, 0, 0));
        frame.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        d.setContentView(frame);
        Window w = d.getWindow();
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        w.setStatusBarColor(Color.BLACK);
        w.setNavigationBarColor(Color.BLACK);
        w.getDecorView().setSystemUiVisibility(0);  // light icons on the black bars
        d.show();
    }

    void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
