package com.coviespark.meetpilot;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/** Builds every notification the app shows: local reminders and push messages. */
public final class NotificationHelper {

    public static final String CHANNEL_REMINDERS = "meet_reminders";
    public static final String CHANNEL_GROUP = "group_updates";
    public static final String EXTRA_TAB = "open_tab";

    private static final String PREFS = "meetpilot_notifications";
    private static final long DUPLICATE_WINDOW_MS = 10 * 60_000L;

    private NotificationHelper() {
    }

    public static void createChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel reminders = new NotificationChannel(
                CHANNEL_REMINDERS, "Meeting reminders", NotificationManager.IMPORTANCE_HIGH);
        reminders.setDescription("Reminders before your Google Meet sessions");
        nm.createNotificationChannel(reminders);

        NotificationChannel group = new NotificationChannel(
                CHANNEL_GROUP, "Group meeting updates", NotificationManager.IMPORTANCE_HIGH);
        group.setDescription("New, changed or cancelled meetings in your groups");
        nm.createNotificationChannel(group);
    }

    private static int flags() {
        return PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
    }

    /** The same id is used by the local alarm and the push reminder, so they never show twice. */
    public static int reminderId(String meetingId, int minutes) {
        return ReminderScheduler.keyOf(meetingId) * 10 + ReminderScheduler.slotOf(minutes);
    }

    public static void showReminder(Context context, String meetingId, String link, String label,
                                    int minutes, boolean fullScreen) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || link == null) {
            return;
        }
        createChannels(context);
        int id = reminderId(meetingId, minutes);

        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent joinPi = PendingIntent.getActivity(context, id, open, flags());

        Intent app = new Intent(context, MainActivity.class);
        app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent appPi = PendingIntent.getActivity(context, ~id, app, flags());

        String heading;
        String text;
        if (minutes > 0) {
            heading = "Meeting in " + minutes + " minutes";
            text = label + ". Tap Join when you're ready.";
        } else {
            heading = "Your meeting is starting";
            text = fullScreen ? "Opening " + label : label + ". Tap Join.";
        }

        NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_REMINDERS)
                .setSmallIcon(R.drawable.ic_stat_meetpilot)
                .setColor(ContextCompat.getColor(context, R.color.gradient_start))
                .setContentTitle(heading)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(minutes > 0 ? appPi : joinPi)
                .addAction(0, "Join", joinPi);
        if (fullScreen) {
            // Lets the phone pop the meeting open even when the screen is locked.
            b.setFullScreenIntent(joinPi, true);
        }
        try {
            nm.notify(id, b.build());
            prefs(context).edit().putLong("n" + id, System.currentTimeMillis()).apply();
        } catch (SecurityException ignored) {
            // notification permission denied on Android 13+
        }
    }

    /** True if this reminder was already shown a moment ago (for example by the local alarm). */
    public static boolean recentlyShown(Context context, String meetingId, int minutes) {
        long last = prefs(context).getLong("n" + reminderId(meetingId, minutes), 0);
        return System.currentTimeMillis() - last < DUPLICATE_WINDOW_MS;
    }

    /** A push message about a group meeting being added, moved or cancelled. */
    public static void showGroupUpdate(Context context, String meetingId, String title, String body) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        createChannels(context);
        int id = ("group" + meetingId + title).hashCode();

        Intent app = new Intent(context, MainActivity.class);
        app.putExtra(EXTRA_TAB, "meetings");
        app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(context, id, app, flags());

        NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_GROUP)
                .setSmallIcon(R.drawable.ic_stat_meetpilot)
                .setColor(ContextCompat.getColor(context, R.color.gradient_start))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setAutoCancel(true)
                .setContentIntent(pi);
        try {
            nm.notify(id, b.build());
        } catch (SecurityException ignored) {
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
