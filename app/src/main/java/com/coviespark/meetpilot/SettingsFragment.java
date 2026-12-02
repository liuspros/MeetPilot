package com.coviespark.meetpilot;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/** Account, reminder choices and auto-open behaviour. */
public class SettingsFragment extends Fragment {

    private TextView name;
    private TextView email;
    private TextView verifyStatus;
    private View verifyButton;
    private TextView overlayStatus;
    private boolean remindersChanged;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ((TextView) view.findViewById(R.id.header_title)).setText("Settings");
        ((TextView) view.findViewById(R.id.header_subtitle)).setText("Account, reminders and notifications");

        name = view.findViewById(R.id.set_name);
        email = view.findViewById(R.id.set_email);
        verifyStatus = view.findViewById(R.id.set_verify_status);
        verifyButton = view.findViewById(R.id.set_verify_btn);
        overlayStatus = view.findViewById(R.id.overlay_status);

        bindReminder(view, R.id.cb_60, 60);
        bindReminder(view, R.id.cb_30, 30);
        bindReminder(view, R.id.cb_20, 20);
        bindReminder(view, R.id.cb_15, 15);
        bindReminder(view, R.id.cb_10, 10);
        bindReminder(view, R.id.cb_5, 5);

        CompoundButton autoOpen = view.findViewById(R.id.cb_auto_open);
        autoOpen.setChecked(AppSettings.isAutoOpen(requireContext()));
        autoOpen.setOnCheckedChangeListener((b, checked) -> AppSettings.setAutoOpen(requireContext(), checked));

        view.findViewById(R.id.button_overlay).setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + requireContext().getPackageName())));
            } catch (Exception ignored) {
            }
        });
        view.findViewById(R.id.button_notifications).setOnClickListener(v -> openNotificationSettings());

        verifyButton.setOnClickListener(v -> {
            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            if (user != null) {
                user.sendEmailVerification().addOnCompleteListener(task -> toast(task.isSuccessful()
                        ? "Verification email sent. Check your inbox."
                        : "Could not send the email. Try again later."));
            }
        });
        view.findViewById(R.id.button_signout).setOnClickListener(v -> confirmSignOut());

        TextView version = view.findViewById(R.id.set_version);
        try {
            String v = requireContext().getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0).versionName;
            version.setText("MeetPilot " + v);
        } catch (PackageManager.NameNotFoundException ignored) {
            version.setText("MeetPilot");
        }
        updateAccount();
    }

    private void bindReminder(View root, int viewId, final int minutes) {
        CompoundButton box = root.findViewById(viewId);
        box.setChecked(AppSettings.isReminderEnabled(requireContext(), minutes));
        box.setOnCheckedChangeListener((b, checked) -> {
            AppSettings.setReminderEnabled(requireContext(), minutes, checked);
            remindersChanged = true;
        });
    }

    private void updateAccount() {
        if (name == null) {
            return;
        }
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            return;
        }
        name.setText(Repository.get(requireContext()).displayName());
        email.setText(user.getEmail());
        boolean verified = user.isEmailVerified();
        verifyStatus.setText(verified ? "Email verified" : "Email not verified yet");
        verifyButton.setVisibility(verified ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onResume() {
        super.onResume();
        boolean allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || Settings.canDrawOverlays(requireContext());
        overlayStatus.setText(allowed
                ? "Display over other apps: allowed. Auto-open is reliable."
                : "Display over other apps: not allowed. Auto-open may be blocked by Android.");
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null) {
            user.reload().addOnCompleteListener(task -> {
                if (isAdded()) {
                    updateAccount();
                }
            });
        }
    }

    /** Apply the new reminder choices to every saved meeting when leaving the screen. */
    @Override
    public void onPause() {
        super.onPause();
        applyReminderChanges();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            applyReminderChanges();
        }
    }

    private void applyReminderChanges() {
        if (remindersChanged && getContext() != null) {
            remindersChanged = false;
            ReminderScheduler.rescheduleAll(requireContext().getApplicationContext(),
                    MeetingStore.load(requireContext()));
        }
    }

    private void openNotificationSettings() {
        Context context = requireContext();
        Intent intent;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
        } else {
            intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + context.getPackageName()));
        }
        try {
            startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    private void confirmSignOut() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Sign out?")
                .setMessage("Reminders and notifications stop on this phone until you sign in again.")
                .setPositiveButton("Sign out", (d, w) -> {
                    final android.app.Activity activity = requireActivity();
                    Repository.get(activity).signOut(() -> {
                        Intent intent = new Intent(activity, AuthActivity.class);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        activity.startActivity(intent);
                        activity.finish();
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void toast(String message) {
        if (getContext() != null) {
            Toast.makeText(getContext(), message, Toast.LENGTH_LONG).show();
        }
    }
}
