package com.coviespark.meetpilot;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Map;

/**
 * Receives push notifications from Firebase Cloud Messaging.
 *
 * The server sends data-only messages, so this class always runs, even when the app is closed.
 * Message types: new_meeting, meeting_updated, meeting_cancelled and reminder.
 */
public class MeetPilotMessagingService extends FirebaseMessagingService {

    @Override
    public void onNewToken(@NonNull String token) {
        Repository.get(this).saveToken(token);
    }

    @Override
    public void onMessageReceived(@NonNull RemoteMessage message) {
        Map<String, String> data = message.getData();
        String type = data.get("type");
        String meetingId = data.get("meetingId") == null ? "" : data.get("meetingId");

        // Start syncing so the new or changed meeting gets its local alarms right away.
        Repository.get(this).start();

        if ("reminder".equals(type)) {
            int minutes = 0;
            try {
                minutes = Integer.parseInt(String.valueOf(data.get("minutes")));
            } catch (NumberFormatException ignored) {
            }
            // Skip when the local alarm already showed this reminder.
            if (!meetingId.isEmpty() && data.get("link") != null
                    && !NotificationHelper.recentlyShown(this, meetingId, minutes)) {
                String label = data.get("label") == null ? "Your meeting" : data.get("label");
                NotificationHelper.showReminder(this, meetingId, data.get("link"), label, minutes, false);
            }
            return;
        }

        String title = data.get("title");
        String body = data.get("body");
        if (title == null && message.getNotification() != null) {
            title = message.getNotification().getTitle();
            body = message.getNotification().getBody();
        }
        if (title != null) {
            NotificationHelper.showGroupUpdate(this, meetingId, title, body == null ? "" : body);
        }
    }
}
