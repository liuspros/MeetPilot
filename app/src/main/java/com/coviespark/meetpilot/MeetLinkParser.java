package com.coviespark.meetpilot;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds a Google Meet link inside any pasted or shared text. */
public final class MeetLinkParser {

    private static final Pattern PATTERN = Pattern.compile(
            "(?:https?://)?meet\\.google\\.com/([a-z0-9]+(?:-[a-z0-9]+)*)(?:\\?[^\\s]*)?",
            Pattern.CASE_INSENSITIVE);

    public static final class Result {
        public final String link;
        public final String code;

        Result(String link, String code) {
            this.link = link;
            this.code = code;
        }
    }

    private MeetLinkParser() {
    }

    /** Returns the first Meet link found in the text, or null if there is none. */
    public static Result parse(String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = PATTERN.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        String raw = matcher.group();
        String link = raw.toLowerCase().startsWith("http") ? raw : "https://" + raw;
        return new Result(link, matcher.group(1));
    }
}
