package com.coviespark.meetpilot;

/** One scheduled Google Meet session. */
public class Meeting {
    public final long id;
    public final String link;
    public final String code;
    public final long startMillis;
    /** Optional name the user gave the meeting. Empty if none. */
    public final String title;

    public Meeting(long id, String link, String code, long startMillis) {
        this(id, link, code, startMillis, "");
    }

    public Meeting(long id, String link, String code, long startMillis, String title) {
        this.id = id;
        this.link = link;
        this.code = code;
        this.startMillis = startMillis;
        this.title = title == null ? "" : title.trim();
    }

    public Meeting withTitle(String newTitle) {
        return new Meeting(id, link, code, startMillis, newTitle);
    }

    public Meeting withStart(long newStartMillis) {
        return new Meeting(id, link, code, newStartMillis, title);
    }

    /** What to show as the card heading. */
    public String label() {
        return title.isEmpty() ? "Meet: " + code : title;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Meeting && ((Meeting) o).id == id;
    }

    @Override
    public int hashCode() {
        return Long.valueOf(id).hashCode();
    }
}
