package com.coviespark.meetpilot;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The "Add meeting" form: link, optional title, who to share with, and the start time. */
public class AddMeetingSheet extends BottomSheetDialogFragment {

    private static final String ARG_LINK = "link";

    private final SimpleDateFormat dateFormat = new SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault());
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("h:mm a", Locale.getDefault());

    private long startMillis;
    private int selectedGroup = 0; // 0 = just me, otherwise index + 1 into groups
    private List<Group> groups = new ArrayList<>();

    private TextInputLayout tilLink;
    private TextInputEditText etLink;
    private TextInputEditText etTitle;
    private MaterialButton btnDate;
    private MaterialButton btnTime;

    public static void showSheet(FragmentManager fm, String prefillLink) {
        AddMeetingSheet sheet = new AddMeetingSheet();
        Bundle args = new Bundle();
        args.putString(ARG_LINK, prefillLink);
        sheet.setArguments(args);
        sheet.show(fm, "add_meeting");
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog instanceof BottomSheetDialog) {
            BottomSheetBehavior<?> behavior = ((BottomSheetDialog) dialog).getBehavior();
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_add_meeting, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        tilLink = view.findViewById(R.id.til_link);
        etLink = view.findViewById(R.id.et_link);
        etTitle = view.findViewById(R.id.et_title);
        btnDate = view.findViewById(R.id.btn_date);
        btnTime = view.findViewById(R.id.btn_time);
        MaterialAutoCompleteTextView dropdown = view.findViewById(R.id.dd_group);

        String prefill = getArguments() == null ? null : getArguments().getString(ARG_LINK);
        if (prefill != null && !prefill.isEmpty()) {
            etLink.setText(prefill);
        }

        // Default start: the next full hour.
        Calendar c = Calendar.getInstance();
        c.add(Calendar.HOUR_OF_DAY, 1);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        startMillis = c.getTimeInMillis();
        updateTimeButtons();

        List<Group> current = Repository.get(requireContext()).groups.getValue();
        groups = current == null ? new ArrayList<Group>() : new ArrayList<>(current);
        List<String> names = new ArrayList<>();
        names.add("Just me");
        for (Group g : groups) {
            names.add("Group: " + g.name);
        }
        dropdown.setAdapter(new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_list_item_1, names));
        dropdown.setText(names.get(0), false);
        dropdown.setOnItemClickListener((parent, v, position, id) -> selectedGroup = position);

        View.OnClickListener pickTime = v -> DateTimePicker.pick(getParentFragmentManager(), startMillis,
                picked -> {
                    startMillis = picked;
                    updateTimeButtons();
                });
        btnDate.setOnClickListener(pickTime);
        btnTime.setOnClickListener(pickTime);

        view.findViewById(R.id.btn_add).setOnClickListener(v -> submit());
    }

    private void updateTimeButtons() {
        Date d = new Date(startMillis);
        btnDate.setText(dateFormat.format(d));
        btnTime.setText(timeFormat.format(d));
    }

    private void submit() {
        tilLink.setError(null);
        String raw = etLink.getText() == null ? "" : etLink.getText().toString();
        MeetLinkParser.Result result = MeetLinkParser.parse(raw);
        if (result == null) {
            tilLink.setError("No Google Meet link found");
            return;
        }
        if (startMillis <= System.currentTimeMillis()) {
            Toast.makeText(requireContext(), "That time has already passed. Pick a future time.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Group group = selectedGroup == 0 || selectedGroup > groups.size()
                ? null : groups.get(selectedGroup - 1);
        String title = etTitle.getText() == null ? "" : etTitle.getText().toString();

        Repository.get(requireContext())
                .addMeeting(result.link, result.code, startMillis, title, group)
                .addOnFailureListener(e -> {
                    if (getContext() != null) {
                        Toast.makeText(getContext(), Repository.friendlyError(e), Toast.LENGTH_LONG).show();
                    }
                });
        Toast.makeText(requireContext(), group == null
                ? "Meeting added. Reminders set."
                : "Meeting added. Group members will be notified.", Toast.LENGTH_SHORT).show();
        dismiss();
    }
}
