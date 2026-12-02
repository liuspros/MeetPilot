package com.coviespark.meetpilot;

import android.app.Application;

public class MeetPilotApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationHelper.createChannels(this);
    }
}
