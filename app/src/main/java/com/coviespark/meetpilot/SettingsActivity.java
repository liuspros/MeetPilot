package com.coviespark.meetpilot;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

/** Choose which reminders you get and whether Meet opens by itself at start time. */
public class SettingsActivity extends AppCompatActivity {

    private TextView overlayStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        bindReminder(R.id.cb_60, 60);
        bindReminder(R.id.cb_30, 30);
        bindReminder(R.id.cb_20, 20);
        bindReminder(R.id.cb_15, 15);
        bindReminder(R.id.cb_10, 10);
        bindReminder(R.id.cb_5, 5);

        CheckBox autoOpen = findViewById(R.id.cb_auto_open);
        autoOpen.setChecked(AppSettings.isAutoOpen(this));
        autoOpen.setOnCheckedChangeListener((b, checked) -> AppSettings.setAutoOpen(this, checked));

        overlayStatus = findViewById(R.id.overlay_status);
        findViewById(R.id.button_overlay).setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {
            }
        });
    }

    private void bindReminder(int viewId, final int minutes) {
        CheckBox box = findViewById(viewId);
        box.setChecked(AppSettings.isReminderEnabled(this, minutes));
        box.setOnCheckedChangeListener((b, checked) -> AppSettings.setReminderEnabled(this, minutes, checked));
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this);
        overlayStatus.setText(allowed
                ? "Display over other apps: allowed. Auto-open is reliable."
                : "Display over other apps: not allowed. Auto-open may be blocked by Android.");
    }

    /** Apply the new reminder choices to every saved meeting when leaving the screen. */
    @Override
    protected void onPause() {
        super.onPause();
        ReminderScheduler.rescheduleAll(this, MeetingStore.load(this));
    }
}
