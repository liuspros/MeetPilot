package com.coviespark.meetpilot;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import androidx.core.app.NotificationCompat;

/** Runs when a reminder alarm fires: shows a notification, and at start time opens the meeting. */
public class ReminderReceiver extends BroadcastReceiver {

    private static final String CHANNEL_ID = "meet_reminders";

    @Override
    public void onReceive(Context context, Intent intent) {
        long id = intent.getLongExtra(ReminderScheduler.EXTRA_ID, 0);
        String link = intent.getStringExtra(ReminderScheduler.EXTRA_LINK);
        String code = intent.getStringExtra(ReminderScheduler.EXTRA_CODE);
        String title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE);
        int minutes = intent.getIntExtra(ReminderScheduler.EXTRA_MINUTES, 0);
        if (link == null) {
            return;
        }
        String label = (title == null || title.trim().isEmpty()) ? "Meet: " + code : title;

        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        createChannel(nm);

        boolean autoOpen = minutes == 0 && AppSettings.isAutoOpen(context);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        int notifId = (int) (Math.abs(id / 1000L) % 100_000_000L) * 10 + minutesToSlot(minutes);

        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent joinPi = PendingIntent.getActivity(context, notifId, open, flags);

        Intent app = new Intent(context, MainActivity.class);
        app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent appPi = PendingIntent.getActivity(context, notifId + 500_000_000, app, flags);

        String heading;
        String text;
        if (minutes > 0) {
            heading = "Meeting in " + minutes + " minutes";
            text = label + ". Tap Join when you're ready.";
        } else if (autoOpen) {
            heading = "Your meeting is starting";
            text = "Opening " + label;
        } else {
            heading = "Your meeting is starting";
            text = label + ". Tap Join.";
        }

        NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(heading)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(minutes > 0 ? appPi : joinPi)
                .addAction(0, "Join", joinPi);

        if (autoOpen) {
            // Lets the phone pop the meeting open even when the screen is locked.
            b.setFullScreenIntent(joinPi, true);
        }

        try {
            nm.notify(notifId, b.build());
        } catch (SecurityException ignored) {
            // notification permission denied on Android 13+
        }

        if (autoOpen) {
            // Works reliably when "Display over other apps" is allowed for MeetPilot.
            // Without it, newer Android versions may block this and the notification takes over.
            try {
                context.startActivity(open);
            } catch (Exception ignored) {
            }
        }
    }

    private static int minutesToSlot(int minutes) {
        for (int i = 0; i < ReminderScheduler.OFFSETS_MIN.length; i++) {
            if (ReminderScheduler.OFFSETS_MIN[i] == minutes) {
                return i;
            }
        }
        return 0;
    }

    private static void createChannel(NotificationManager nm) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Meeting reminders", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Reminders before your Google Meet sessions");
            nm.createNotificationChannel(channel);
        }
    }
}
