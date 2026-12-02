package com.coviespark.meetpilot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/** Runs when a reminder alarm fires: shows a notification, and at start time opens the meeting. */
public class ReminderReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String id = intent.getStringExtra(ReminderScheduler.EXTRA_ID);
        String link = intent.getStringExtra(ReminderScheduler.EXTRA_LINK);
        String code = intent.getStringExtra(ReminderScheduler.EXTRA_CODE);
        String title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE);
        int minutes = intent.getIntExtra(ReminderScheduler.EXTRA_MINUTES, 0);
        if (id == null || link == null) {
            return;
        }
        String label = (title == null || title.trim().isEmpty()) ? "Meet: " + code : title;
        boolean autoOpen = minutes == 0 && AppSettings.isAutoOpen(context);

        NotificationHelper.showReminder(context, id, link, label, minutes, autoOpen);

        if (autoOpen) {
            // Works reliably when "Display over other apps" is allowed for MeetPilot.
            // Without it, newer Android versions may block this and the notification takes over.
            try {
                Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(open);
            } catch (Exception ignored) {
            }
        }
    }
}
