package com.coviespark.meetpilot;

import androidx.fragment.app.FragmentManager;

import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.util.Calendar;
import java.util.TimeZone;

/** Picks a date and then a time, and hands back the combined moment in milliseconds. */
public final class DateTimePicker {

    public interface Callback {
        void onPicked(long startMillis);
    }

    private DateTimePicker() {
    }

    public static void pick(final FragmentManager fm, long initialMillis, final Callback callback) {
        final Calendar initial = Calendar.getInstance();
        initial.setTimeInMillis(initialMillis);

        // The date picker works in UTC midnight, so convert to and from it carefully.
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH));

        CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setValidator(DateValidatorPointForward.now())
                .build();
        MaterialDatePicker<Long> datePicker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Meeting date")
                .setSelection(utc.getTimeInMillis())
                .setCalendarConstraints(constraints)
                .build();

        datePicker.addOnPositiveButtonClickListener(selection -> {
            Calendar picked = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            picked.setTimeInMillis(selection);
            final int year = picked.get(Calendar.YEAR);
            final int month = picked.get(Calendar.MONTH);
            final int day = picked.get(Calendar.DAY_OF_MONTH);

            final MaterialTimePicker timePicker = new MaterialTimePicker.Builder()
                    .setTimeFormat(TimeFormat.CLOCK_12H)
                    .setHour(initial.get(Calendar.HOUR_OF_DAY))
                    .setMinute(initial.get(Calendar.MINUTE))
                    .setTitleText("Start time")
                    .build();
            timePicker.addOnPositiveButtonClickListener(v -> {
                Calendar chosen = Calendar.getInstance();
                chosen.set(year, month, day, timePicker.getHour(), timePicker.getMinute(), 0);
                chosen.set(Calendar.MILLISECOND, 0);
                callback.onPicked(chosen.getTimeInMillis());
            });
            timePicker.show(fm, "time_picker");
        });
        datePicker.show(fm, "date_picker");
    }
}
