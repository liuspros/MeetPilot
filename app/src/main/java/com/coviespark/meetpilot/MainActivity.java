package com.coviespark.meetpilot;

import android.Manifest;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Step 3: the channel screen. Paste (or share) a Meet link, pick the start time, and get a card
 * with reminders. Cards can be renamed, rescheduled, added to the phone calendar and recorded.
 * The top-right menu has calendar import, recordings and settings.
 */
public class MainActivity extends AppCompatActivity implements MeetingAdapter.Listener {

    private static final int REQ_NOTIFICATIONS = 1;
    private static final int REQ_RECORD_AUDIO = 2;
    private static final int REQ_READ_CALENDAR = 3;

    private List<Meeting> meetings = new ArrayList<>();
    private MeetingAdapter adapter;
    private RecyclerView list;
    private View emptyView;
    private EditText input;
    private Meeting pendingRecordMeeting;

    private final SimpleDateFormat shortFormat =
            new SimpleDateFormat("EEE d MMM, h:mm a", Locale.getDefault());

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            adapter.notifyDataSetChanged();
            handler.postDelayed(this, 30_000);
        }
    };

    private interface TimeCallback {
        void onPicked(long startMillis);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        list = findViewById(R.id.meeting_list);
        emptyView = findViewById(R.id.empty_view);
        input = findViewById(R.id.link_input);
        ImageButton send = findViewById(R.id.send_button);

        Toolbar toolbar = findViewById(R.id.toolbar);
        toolbar.inflateMenu(R.menu.main_menu);
        toolbar.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_import) {
                importFromCalendar();
                return true;
            } else if (id == R.id.action_recordings) {
                showRecordings();
                return true;
            } else if (id == R.id.action_settings) {
                startActivity(new Intent(this, SettingsActivity.class));
                return true;
            }
            return false;
        });

        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(true);
        list.setLayoutManager(layoutManager);
        meetings = MeetingStore.load(this);
        adapter = new MeetingAdapter(meetings, this);
        list.setAdapter(adapter);

        send.setOnClickListener(v -> handleText(input.getText().toString()));
        updateEmptyState();
        askForPermissions();

        if (savedInstanceState == null) {
            handleIntent(getIntent());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(refresh);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refresh);
    }

    /** A link shared from another app (WhatsApp, Chrome, Gmail...) arrives as ACTION_SEND. */
    private void handleIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        if (Intent.ACTION_SEND.equals(intent.getAction()) && "text/plain".equals(intent.getType())) {
            String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (shared != null) {
                handleText(shared);
            }
        }
    }

    private void handleText(String text) {
        final MeetLinkParser.Result result = MeetLinkParser.parse(text);
        if (result == null) {
            Toast.makeText(this, "No Google Meet link found in that text.", Toast.LENGTH_SHORT).show();
            return;
        }
        input.setText("");
        pickDateTime(new TimeCallback() {
            @Override
            public void onPicked(long startMillis) {
                addMeeting(result.link, result.code, startMillis, "", true);
            }
        });
    }

    // ---------------------------------------------------------------- date & time

    private void pickDateTime(final TimeCallback callback) {
        final Calendar now = Calendar.getInstance();

        DatePickerDialog dateDialog = new DatePickerDialog(this, (view, year, month, day) -> {
            TimePickerDialog timeDialog = new TimePickerDialog(this, (timeView, hour, minute) -> {
                Calendar chosen = Calendar.getInstance();
                chosen.set(year, month, day, hour, minute, 0);
                chosen.set(Calendar.MILLISECOND, 0);
                if (chosen.getTimeInMillis() <= System.currentTimeMillis()) {
                    Toast.makeText(this, "That time has already passed. Pick a future time.",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                callback.onPicked(chosen.getTimeInMillis());
            }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), false);
            timeDialog.setTitle("When does the meeting start?");
            timeDialog.show();
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH));

        dateDialog.setTitle("Meeting date");
        dateDialog.getDatePicker().setMinDate(System.currentTimeMillis() - 1000);
        dateDialog.show();
    }

    // ---------------------------------------------------------------- list changes

    /** Ids are spaced at least a second apart so every meeting gets its own alarms. */
    private long nextId() {
        long id = System.currentTimeMillis();
        for (Meeting m : meetings) {
            if (m.id + 1000 > id) {
                id = m.id + 1000;
            }
        }
        return id;
    }

    private boolean alreadyAdded(String code, long startMillis) {
        for (Meeting m : meetings) {
            if (m.code.equalsIgnoreCase(code) && Math.abs(m.startMillis - startMillis) < 60_000) {
                return true;
            }
        }
        return false;
    }

    private Meeting addMeeting(String link, String code, long startMillis, String title,
                               boolean showToast) {
        Meeting meeting = new Meeting(nextId(), link, code, startMillis, title);
        meetings.add(meeting);
        MeetingStore.sort(meetings);
        MeetingStore.save(this, meetings);
        ReminderScheduler.schedule(this, meeting);
        adapter.notifyDataSetChanged();
        list.scrollToPosition(meetings.indexOf(meeting));
        updateEmptyState();
        if (showToast) {
            Toast.makeText(this, "Meeting added. Reminders set.", Toast.LENGTH_SHORT).show();
        }
        return meeting;
    }

    private void replaceMeeting(Meeting old, Meeting updated) {
        int index = meetings.indexOf(old);
        if (index < 0) {
            return;
        }
        ReminderScheduler.cancel(this, old);
        meetings.set(index, updated);
        MeetingStore.sort(meetings);
        MeetingStore.save(this, meetings);
        ReminderScheduler.schedule(this, updated);
        adapter.notifyDataSetChanged();
    }

    private void updateEmptyState() {
        emptyView.setVisibility(meetings.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // ---------------------------------------------------------------- card actions

    @Override
    public void onOpen(Meeting meeting) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(meeting.link)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app found to open this link.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onRemove(Meeting meeting) {
        int index = meetings.indexOf(meeting);
        if (index >= 0) {
            ReminderScheduler.cancel(this, meeting);
            meetings.remove(index);
            MeetingStore.save(this, meetings);
            adapter.notifyItemRemoved(index);
            updateEmptyState();
        }
    }

    @Override
    public void onMore(final Meeting meeting) {
        final boolean recording = RecorderService.isRecording();
        String[] options = {
                "Edit title",
                "Change time",
                "Add to phone calendar",
                recording ? "Stop recording" : "Record audio"
        };
        new AlertDialog.Builder(this)
                .setTitle(meeting.label())
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        editTitle(meeting);
                    } else if (which == 1) {
                        changeTime(meeting);
                    } else if (which == 2) {
                        addToCalendar(meeting);
                    } else if (recording) {
                        stopRecording();
                    } else {
                        startRecordingFor(meeting);
                    }
                })
                .show();
    }

    private void editTitle(final Meeting meeting) {
        final EditText field = new EditText(this);
        field.setHint("e.g. Weekly class");
        field.setText(meeting.title);
        field.setSelection(field.getText().length());
        new AlertDialog.Builder(this)
                .setTitle("Meeting title")
                .setView(field)
                .setPositiveButton("Save", (d, w) ->
                        replaceMeeting(meeting, meeting.withTitle(field.getText().toString())))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void changeTime(final Meeting meeting) {
        pickDateTime(new TimeCallback() {
            @Override
            public void onPicked(long startMillis) {
                replaceMeeting(meeting, meeting.withStart(startMillis));
                Toast.makeText(MainActivity.this, "Time updated. Reminders reset.",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    // ---------------------------------------------------------------- calendar

    /** Opens the phone's calendar app with the event filled in. Needs no permission. */
    private void addToCalendar(Meeting meeting) {
        Intent intent = new Intent(Intent.ACTION_INSERT)
                .setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, meeting.label())
                .putExtra(CalendarContract.Events.EVENT_LOCATION, meeting.link)
                .putExtra(CalendarContract.Events.DESCRIPTION, "Google Meet: " + meeting.link)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, meeting.startMillis)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, meeting.startMillis + 60 * 60_000L);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No calendar app found.", Toast.LENGTH_SHORT).show();
        }
    }

    /** Finds Meet links in the next 14 days of calendar events and lets you pick which to add. */
    private void importFromCalendar() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.READ_CALENDAR}, REQ_READ_CALENDAR);
            return;
        }
        Toast.makeText(this, "Looking through your calendar...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final List<Meeting> found = queryCalendar();
            runOnUiThread(() -> showImportDialog(found));
        }).start();
    }

    private List<Meeting> queryCalendar() {
        List<Meeting> found = new ArrayList<>();
        long now = System.currentTimeMillis();
        long end = now + 14L * 24 * 60 * 60 * 1000;
        Uri.Builder builder = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(builder, now);
        ContentUris.appendId(builder, end);
        String[] projection = {
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.DESCRIPTION,
                CalendarContract.Instances.EVENT_LOCATION
        };
        Cursor c = null;
        try {
            c = getContentResolver().query(builder.build(), projection, null, null,
                    CalendarContract.Instances.BEGIN + " ASC");
            if (c == null) {
                return found;
            }
            long fakeId = 0;
            while (c.moveToNext()) {
                String title = c.getString(0);
                long begin = c.getLong(1);
                String description = c.getString(2);
                String location = c.getString(3);
                if (begin <= now) {
                    continue;
                }
                String text = (location == null ? "" : location) + "\n"
                        + (description == null ? "" : description);
                MeetLinkParser.Result r = MeetLinkParser.parse(text);
                if (r == null || alreadyAdded(r.code, begin)) {
                    continue;
                }
                // Rebuild a clean link: calendar text can wrap the link in HTML.
                found.add(new Meeting(fakeId++, "https://meet.google.com/" + r.code, r.code,
                        begin, title));
            }
        } catch (SecurityException ignored) {
            // permission was taken away
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return found;
    }

    private void showImportDialog(final List<Meeting> found) {
        if (found.isEmpty()) {
            Toast.makeText(this, "No new Meet events found in the next 14 days.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        String[] names = new String[found.size()];
        final boolean[] checked = new boolean[found.size()];
        for (int i = 0; i < found.size(); i++) {
            Meeting m = found.get(i);
            names[i] = m.label() + "\n" + shortFormat.format(new Date(m.startMillis));
            checked[i] = true;
        }
        new AlertDialog.Builder(this)
                .setTitle("Add from calendar")
                .setMultiChoiceItems(names, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Add selected", (d, w) -> {
                    int added = 0;
                    for (int i = 0; i < found.size(); i++) {
                        if (checked[i]) {
                            Meeting m = found.get(i);
                            addMeeting(m.link, m.code, m.startMillis, m.title, false);
                            added++;
                        }
                    }
                    Toast.makeText(this, added + " meeting(s) added.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---------------------------------------------------------------- recording

    private void startRecordingFor(Meeting meeting) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            pendingRecordMeeting = meeting;
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO);
            return;
        }
        Intent intent = new Intent(this, RecorderService.class)
                .setAction(RecorderService.ACTION_START)
                .putExtra(RecorderService.EXTRA_CODE, meeting.code);
        ContextCompat.startForegroundService(this, intent);
        Toast.makeText(this,
                "Recording from the microphone. Use the speaker so both sides are heard.",
                Toast.LENGTH_LONG).show();
    }

    private void stopRecording() {
        startService(new Intent(this, RecorderService.class).setAction(RecorderService.ACTION_STOP));
    }

    private void showRecordings() {
        File[] files = RecorderService.recordingsDir(this).listFiles();
        if (files == null || files.length == 0) {
            Toast.makeText(this, "No recordings yet.", Toast.LENGTH_SHORT).show();
            return;
        }
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        final File[] sorted = files;
        String[] names = new String[sorted.length];
        for (int i = 0; i < sorted.length; i++) {
            names[i] = sorted[i].getName() + "\n" + shortFormat.format(new Date(sorted[i].lastModified()));
        }
        new AlertDialog.Builder(this)
                .setTitle("Recordings")
                .setItems(names, (d, which) -> recordingOptions(sorted[which]))
                .setNegativeButton("Close", null)
                .show();
    }

    private void recordingOptions(final File file) {
        new AlertDialog.Builder(this)
                .setTitle(file.getName())
                .setItems(new String[]{"Play", "Share", "Delete"}, (d, which) -> {
                    if (which == 2) {
                        //noinspection ResultOfMethodCallIgnored
                        file.delete();
                        Toast.makeText(this, "Deleted.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
                    Intent intent;
                    if (which == 0) {
                        intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "audio/mp4");
                    } else {
                        intent = Intent.createChooser(new Intent(Intent.ACTION_SEND)
                                .setType("audio/mp4")
                                .putExtra(Intent.EXTRA_STREAM, uri), "Share recording");
                    }
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try {
                        startActivity(intent);
                    } catch (ActivityNotFoundException e) {
                        Toast.makeText(this, "No app found to do that.", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    // ---------------------------------------------------------------- permissions

    /** Asks for notification permission (Android 13+) and exact alarms (Android 12+). */
    private void askForPermissions() {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        } else {
            askForExactAlarms();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == REQ_NOTIFICATIONS) {
            askForExactAlarms();
        } else if (requestCode == REQ_RECORD_AUDIO) {
            if (granted && pendingRecordMeeting != null) {
                startRecordingFor(pendingRecordMeeting);
            } else {
                Toast.makeText(this, "Microphone permission is needed to record.",
                        Toast.LENGTH_SHORT).show();
            }
            pendingRecordMeeting = null;
        } else if (requestCode == REQ_READ_CALENDAR) {
            if (granted) {
                importFromCalendar();
            } else {
                Toast.makeText(this, "Calendar permission is needed to import events.",
                        Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void askForExactAlarms() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && !ReminderScheduler.canUseExactAlarms(this)) {
            Toast.makeText(this, "Allow \"Alarms & reminders\" so reminders arrive on time.",
                    Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {
            }
        }
    }
}
