package com.coviespark.meetpilot;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.List;

/** Sets (and cancels) the alarms that fire before a meeting and at its start. */
public final class ReminderScheduler {

    /**
     * Every reminder time the app knows about, in minutes before the start (0 = the start itself).
     * The Settings screen decides which of these are switched on. Keep the order: the position
     * in this array is part of each alarm's identity.
     */
    public static final int[] OFFSETS_MIN = {30, 20, 10, 5, 0, 60, 15};

    static final String EXTRA_ID = "id";
    static final String EXTRA_LINK = "link";
    static final String EXTRA_CODE = "code";
    static final String EXTRA_TITLE = "title";
    static final String EXTRA_MINUTES = "minutes";

    private ReminderScheduler() {
    }

    public static void schedule(Context context, Meeting meeting) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        long now = System.currentTimeMillis();
        for (int i = 0; i < OFFSETS_MIN.length; i++) {
            if (!AppSettings.isReminderEnabled(context, OFFSETS_MIN[i])) {
                continue;
            }
            long trigger = meeting.startMillis - OFFSETS_MIN[i] * 60_000L;
            if (trigger <= now) {
                continue; // that reminder time is already past
            }
            PendingIntent pi = pendingIntent(context, meeting, i, PendingIntent.FLAG_UPDATE_CURRENT);
            setAlarm(am, trigger, pi);
        }
    }

    public static void cancel(Context context, Meeting meeting) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        for (int i = 0; i < OFFSETS_MIN.length; i++) {
            PendingIntent pi = pendingIntent(context, meeting, i, PendingIntent.FLAG_UPDATE_CURRENT);
            am.cancel(pi);
            pi.cancel();
        }
    }

    public static void rescheduleAll(Context context, List<Meeting> meetings) {
        for (Meeting m : meetings) {
            cancel(context, m);
            schedule(context, m);
        }
    }

    /** True if the phone lets us set exact alarms (Android 12+ can switch this off). */
    public static boolean canUseExactAlarms(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true;
        }
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    private static void setAlarm(AlarmManager am, long trigger, PendingIntent pi) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (canExact(am)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
            }
        } else {
            am.setExact(AlarmManager.RTC_WAKEUP, trigger, pi);
        }
    }

    private static boolean canExact(AlarmManager am) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms();
    }

    private static PendingIntent pendingIntent(Context context, Meeting meeting, int index, int flags) {
        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.setAction("com.coviespark.meetpilot.REMINDER." + meeting.id + "." + index);
        intent.putExtra(EXTRA_ID, meeting.id);
        intent.putExtra(EXTRA_LINK, meeting.link);
        intent.putExtra(EXTRA_CODE, meeting.code);
        intent.putExtra(EXTRA_TITLE, meeting.title);
        intent.putExtra(EXTRA_MINUTES, OFFSETS_MIN[index]);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(context, requestCode(meeting, index), intent, flags);
    }

    static int requestCode(Meeting meeting, int index) {
        int base = (int) (Math.abs(meeting.id / 1000L) % 100_000_000L);
        return base * 10 + index;
    }
}
