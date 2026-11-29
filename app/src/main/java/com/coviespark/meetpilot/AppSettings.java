package com.coviespark.meetpilot;

import android.content.Context;
import android.content.SharedPreferences;

/** The user's choices from the Settings screen. */
public final class AppSettings {

    private static final String PREFS = "meetpilot_settings";
    private static final String KEY_AUTO_OPEN = "auto_open";
    private static final String KEY_REMIND_PREFIX = "remind_";

    private AppSettings() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The start-time notification (0 minutes) is always on. */
    public static boolean isReminderEnabled(Context c, int minutesBefore) {
        if (minutesBefore == 0) {
            return true;
        }
        boolean def = minutesBefore == 30 || minutesBefore == 20
                || minutesBefore == 10 || minutesBefore == 5;
        return prefs(c).getBoolean(KEY_REMIND_PREFIX + minutesBefore, def);
    }

    public static void setReminderEnabled(Context c, int minutesBefore, boolean enabled) {
        prefs(c).edit().putBoolean(KEY_REMIND_PREFIX + minutesBefore, enabled).apply();
    }

    public static boolean isAutoOpen(Context c) {
        return prefs(c).getBoolean(KEY_AUTO_OPEN, true);
    }

    public static void setAutoOpen(Context c, boolean enabled) {
        prefs(c).edit().putBoolean(KEY_AUTO_OPEN, enabled).apply();
    }
}
