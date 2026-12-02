package com.coviespark.meetpilot;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The home tab: upcoming meetings (yours and your groups') as cards, with a button to add one.
 * Cards can be renamed, rescheduled, shared, added to the phone calendar and recorded.
 */
public class MeetingsFragment extends Fragment implements MeetingAdapter.Listener {

    private MeetingAdapter adapter;
    private View emptyView;
    private TextView greeting;
    private TextView subtitle;
    private Meeting pendingRecordMeeting;

    private final SimpleDateFormat shortFormat =
            new SimpleDateFormat("EEE d MMM, h:mm a", Locale.getDefault());

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (adapter != null) {
                adapter.notifyItemRangeChanged(0, adapter.getItemCount(), MeetingAdapter.TICK);
                updateSubtitle();
            }
            handler.postDelayed(this, 30_000);
        }
    };

    private ActivityResultLauncher<String> micPermission;
    private ActivityResultLauncher<String> calendarPermission;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        micPermission = registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted && pendingRecordMeeting != null) {
                        startRecordingFor(pendingRecordMeeting);
                    } else {
                        toast("Microphone permission is needed to record.");
                    }
                    pendingRecordMeeting = null;
                });
        calendarPermission = registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        importFromCalendar();
                    } else {
                        toast("Calendar permission is needed to import events.");
                    }
                });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_meetings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        greeting = view.findViewById(R.id.greeting);
        subtitle = view.findViewById(R.id.subtitle);
        emptyView = view.findViewById(R.id.empty_view);
        RecyclerView list = view.findViewById(R.id.meeting_list);
        final ExtendedFloatingActionButton fab = view.findViewById(R.id.fab_add);

        String name = Repository.get(requireContext()).displayName();
        int space = name.indexOf(' ');
        greeting.setText("Hello, " + (space > 0 ? name.substring(0, space) : name));

        adapter = new MeetingAdapter(this);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setHasFixedSize(false);
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 4) {
                    fab.shrink();
                } else if (dy < -4) {
                    fab.extend();
                }
            }
        });
        fab.setOnClickListener(v -> AddMeetingSheet.showSheet(getParentFragmentManager(), ""));
        view.findViewById(R.id.btn_menu).setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(requireContext(), v);
            menu.getMenu().add(0, 1, 0, "Import from calendar");
            menu.setOnMenuItemClickListener(item -> {
                importFromCalendar();
                return true;
            });
            menu.show();
        });

        Repository.get(requireContext()).meetings.observe(getViewLifecycleOwner(), meetings -> {
            adapter.submitList(new ArrayList<>(meetings), this::updateSubtitle);
            emptyView.setVisibility(meetings.isEmpty() ? View.VISIBLE : View.GONE);
        });
        updateSubtitle();
    }

    @Override
    public void onResume() {
        super.onResume();
        handler.post(tick);
    }

    @Override
    public void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    private void updateSubtitle() {
        if (subtitle == null || adapter == null) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Meeting m : adapter.getCurrentList()) {
            if (m.startMillis > now) {
                subtitle.setText("Next: " + m.label() + "  ·  "
                        + MeetingAdapter.describe(m.startMillis - now).toLowerCase(Locale.getDefault()));
                return;
            }
        }
        subtitle.setText("No upcoming meetings");
    }

    private void toast(String message) {
        if (getContext() != null) {
            Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
        }
    }

    private void toastFailure(Exception e) {
        if (getContext() != null) {
            Toast.makeText(getContext(), Repository.friendlyError(e), Toast.LENGTH_LONG).show();
        }
    }

    // ---------------------------------------------------------------- card actions

    @Override
    public void onOpen(Meeting meeting) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(meeting.link)));
        } catch (ActivityNotFoundException e) {
            toast("No app found to open this link.");
        }
    }

    @Override
    public void onMore(final Meeting meeting) {
        final Repository repo = Repository.get(requireContext());
        final boolean isOwner = meeting.ownerId.equals(repo.currentUid());
        final boolean recording = RecorderService.isRecording();

        final List<String> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        if (isOwner) {
            labels.add("Edit title");
            actions.add(() -> editTitle(meeting));
            labels.add("Change time");
            actions.add(() -> changeTime(meeting));
        }
        labels.add("Share meeting");
        actions.add(() -> shareMeeting(meeting));
        labels.add("Add to phone calendar");
        actions.add(() -> addToCalendar(meeting));
        labels.add(recording ? "Stop recording" : "Record audio");
        actions.add(() -> {
            if (recording) {
                stopRecording();
            } else {
                startRecordingFor(meeting);
            }
        });
        if (repo.canManage(meeting)) {
            labels.add(meeting.isGroup() ? "Delete for everyone" : "Delete");
            actions.add(() -> confirmDelete(meeting));
        }

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(meeting.label())
                .setItems(labels.toArray(new String[0]), (dialog, which) -> actions.get(which).run())
                .show();
    }

    private void confirmDelete(final Meeting meeting) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Delete this meeting?")
                .setMessage(meeting.isGroup()
                        ? "It will be removed for every member of the group."
                        : "Its reminders will be cancelled.")
                .setPositiveButton("Delete", (d, w) ->
                        Repository.get(requireContext()).deleteMeeting(meeting)
                                .addOnFailureListener(this::toastFailure))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void editTitle(final Meeting meeting) {
        View content = getLayoutInflater().inflate(R.layout.dialog_input, null);
        final EditText field = content.findViewById(R.id.et_input);
        ((com.google.android.material.textfield.TextInputLayout) content.findViewById(R.id.til_input))
                .setHint("e.g. Weekly class");
        field.setText(meeting.title);
        field.setSelection(field.getText().length());
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Meeting title")
                .setView(content)
                .setPositiveButton("Save", (d, w) ->
                        Repository.get(requireContext())
                                .updateMeeting(meeting, field.getText().toString(), meeting.startMillis)
                                .addOnFailureListener(this::toastFailure))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void changeTime(final Meeting meeting) {
        DateTimePicker.pick(getParentFragmentManager(), meeting.startMillis, picked -> {
            if (picked <= System.currentTimeMillis()) {
                toast("That time has already passed. Pick a future time.");
                return;
            }
            Repository.get(requireContext()).updateMeeting(meeting, meeting.title, picked)
                    .addOnFailureListener(this::toastFailure);
            toast("Time updated. Reminders reset.");
        });
    }

    private void shareMeeting(Meeting meeting) {
        String text = meeting.label() + "\n"
                + new SimpleDateFormat("EEE, d MMM yyyy 'at' h:mm a", Locale.getDefault())
                .format(new Date(meeting.startMillis)) + "\n" + meeting.link;
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, "Share meeting"));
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
            toast("No calendar app found.");
        }
    }

    /** Finds Meet links in the next 14 days of calendar events and lets you pick which to add. */
    private void importFromCalendar() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.READ_CALENDAR)
                != PackageManager.PERMISSION_GRANTED) {
            calendarPermission.launch(Manifest.permission.READ_CALENDAR);
            return;
        }
        toast("Looking through your calendar...");
        final android.content.Context appContext = requireContext().getApplicationContext();
        final List<Meeting> existing = new ArrayList<>(adapter.getCurrentList());
        new Thread(() -> {
            final List<Meeting> found = queryCalendar(appContext, existing);
            handler.post(() -> {
                if (isAdded()) {
                    showImportDialog(found);
                }
            });
        }).start();
    }

    private List<Meeting> queryCalendar(android.content.Context context, List<Meeting> existing) {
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
            c = context.getContentResolver().query(builder.build(), projection, null, null,
                    CalendarContract.Instances.BEGIN + " ASC");
            if (c == null) {
                return found;
            }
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
                if (r == null || alreadyAdded(existing, r.code, begin)) {
                    continue;
                }
                // Rebuild a clean link: calendar text can wrap the link in HTML.
                found.add(Meeting.draft("https://meet.google.com/" + r.code, r.code, begin, title));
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

    private static boolean alreadyAdded(List<Meeting> existing, String code, long startMillis) {
        for (Meeting m : existing) {
            if (m.code.equalsIgnoreCase(code) && Math.abs(m.startMillis - startMillis) < 60_000) {
                return true;
            }
        }
        return false;
    }

    private void showImportDialog(final List<Meeting> found) {
        if (found.isEmpty()) {
            toast("No new Meet events found in the next 14 days.");
            return;
        }
        String[] names = new String[found.size()];
        final boolean[] checked = new boolean[found.size()];
        for (int i = 0; i < found.size(); i++) {
            Meeting m = found.get(i);
            names[i] = m.label() + "\n" + shortFormat.format(new Date(m.startMillis));
            checked[i] = true;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Add from calendar")
                .setMultiChoiceItems(names, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Add selected", (d, w) -> {
                    int added = 0;
                    for (int i = 0; i < found.size(); i++) {
                        if (checked[i]) {
                            Meeting m = found.get(i);
                            Repository.get(requireContext())
                                    .addMeeting(m.link, m.code, m.startMillis, m.title, null);
                            added++;
                        }
                    }
                    toast(added + " meeting(s) added.");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---------------------------------------------------------------- recording

    private void startRecordingFor(Meeting meeting) {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            pendingRecordMeeting = meeting;
            micPermission.launch(Manifest.permission.RECORD_AUDIO);
            return;
        }
        Intent intent = new Intent(requireContext(), RecorderService.class)
                .setAction(RecorderService.ACTION_START)
                .putExtra(RecorderService.EXTRA_CODE, meeting.code);
        ContextCompat.startForegroundService(requireContext(), intent);
        Toast.makeText(requireContext(),
                "Recording from the microphone. Use the speaker so both sides are heard.",
                Toast.LENGTH_LONG).show();
    }

    private void stopRecording() {
        requireContext().startService(
                new Intent(requireContext(), RecorderService.class).setAction(RecorderService.ACTION_STOP));
    }
}
