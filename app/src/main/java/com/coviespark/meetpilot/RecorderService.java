package com.coviespark.meetpilot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.widget.Toast;

import androidx.core.app.NotificationCompat;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Records audio from the phone's microphone while a meeting runs.
 * It runs as a foreground service so Android keeps it alive with Meet open on screen.
 */
public class RecorderService extends Service {

    public static final String ACTION_START = "com.coviespark.meetpilot.RECORD_START";
    public static final String ACTION_STOP = "com.coviespark.meetpilot.RECORD_STOP";
    public static final String EXTRA_CODE = "code";

    private static final String CHANNEL_ID = "meet_recording";
    private static final int NOTIF_ID = 4242;

    private static volatile boolean recording = false;

    private MediaRecorder recorder;
    private File outFile;

    public static boolean isRecording() {
        return recording;
    }

    /** The folder where recordings are saved. */
    public static File recordingsDir(Context context) {
        File base = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC);
        if (base == null) {
            base = context.getFilesDir();
        }
        File dir = new File(base, "MeetPilot");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopRecording();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        String code = intent == null ? null : intent.getStringExtra(EXTRA_CODE);
        goForeground();
        if (!recording) {
            startRecording(code == null ? "meeting" : code);
        }
        return START_NOT_STICKY;
    }

    private void goForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL_ID, "Recording", NotificationManager.IMPORTANCE_LOW));
        }
        Intent stop = new Intent(this, RecorderService.class).setAction(ACTION_STOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent stopPi = PendingIntent.getService(this, 0, stop, piFlags);
        Notification n = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("MeetPilot is recording")
                .setContentText("Tap Stop when the meeting ends.")
                .setOngoing(true)
                .addAction(0, "Stop", stopPi)
                .build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private void startRecording(String code) {
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        outFile = new File(recordingsDir(this), "meet_" + code + "_" + stamp + ".m4a");
        try {
            recorder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    ? new MediaRecorder(this) : new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(96_000);
            recorder.setAudioSamplingRate(44_100);
            recorder.setOutputFile(outFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            recording = true;
        } catch (Exception e) {
            recording = false;
            releaseRecorder();
            if (outFile != null && outFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outFile.delete();
            }
            Toast.makeText(this, "Could not start recording.", Toast.LENGTH_LONG).show();
            stopForeground(true);
            stopSelf();
        }
    }

    private void stopRecording() {
        if (recorder != null && recording) {
            try {
                recorder.stop();
                Toast.makeText(this, "Recording saved. Find it under Recordings.",
                        Toast.LENGTH_LONG).show();
            } catch (RuntimeException e) {
                // stop() fails if almost nothing was recorded: throw the empty file away
                if (outFile != null) {
                    //noinspection ResultOfMethodCallIgnored
                    outFile.delete();
                }
            }
        }
        recording = false;
        releaseRecorder();
    }

    private void releaseRecorder() {
        if (recorder != null) {
            try {
                recorder.release();
            } catch (Exception ignored) {
            }
            recorder = null;
        }
    }

    @Override
    public void onDestroy() {
        stopRecording();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
