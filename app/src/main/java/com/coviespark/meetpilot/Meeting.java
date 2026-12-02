package com.coviespark.meetpilot;

/** One scheduled Google Meet session (personal, or shared with a group). */
public class Meeting {
    public final String id;
    public final String link;
    public final String code;
    public final long startMillis;
    /** Optional name the user gave the meeting. Empty if none. */
    public final String title;
    public final String ownerId;
    public final String ownerName;
    /** Empty for a personal meeting. */
    public final String groupId;
    public final String groupName;

    public Meeting(String id, String link, String code, long startMillis, String title,
                   String ownerId, String ownerName, String groupId, String groupName) {
        this.id = id == null ? "" : id;
        this.link = link;
        this.code = code;
        this.startMillis = startMillis;
        this.title = title == null ? "" : title.trim();
        this.ownerId = ownerId == null ? "" : ownerId;
        this.ownerName = ownerName == null ? "" : ownerName;
        this.groupId = groupId == null ? "" : groupId;
        this.groupName = groupName == null ? "" : groupName;
    }

    /** A meeting that has not been saved yet (used when importing from the calendar). */
    public static Meeting draft(String link, String code, long startMillis, String title) {
        return new Meeting("", link, code, startMillis, title, "", "", "", "");
    }

    public Meeting withGroupName(String name) {
        return new Meeting(id, link, code, startMillis, title, ownerId, ownerName, groupId, name);
    }

    public boolean isGroup() {
        return !groupId.isEmpty();
    }

    /** What to show as the card heading. */
    public String label() {
        return title.isEmpty() ? "Meet: " + code : title;
    }

    /** True if nothing that affects reminders has changed. */
    public boolean sameSchedule(Meeting other) {
        return other != null && startMillis == other.startMillis
                && title.equals(other.title) && link.equals(other.link);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Meeting && ((Meeting) o).id.equals(id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}
