package com.coviespark.meetpilot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** A class or team whose members share meetings. */
public class Group {
    public final String id;
    public final String name;
    /** The invite code other people type to join. */
    public final String code;
    public final String ownerId;
    public final List<String> memberIds;
    /** Member user id to display name. */
    public final Map<String, String> members;

    public Group(String id, String name, String code, String ownerId,
                 List<String> memberIds, Map<String, String> members) {
        this.id = id;
        this.name = name;
        this.code = code;
        this.ownerId = ownerId;
        this.memberIds = memberIds;
        this.members = members;
    }

    public int memberCount() {
        return memberIds.size();
    }

    public List<String> memberNames() {
        List<String> names = new ArrayList<>();
        for (String uid : memberIds) {
            String n = members.get(uid);
            names.add(n == null || n.isEmpty() ? "Member" : n);
        }
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Group && ((Group) o).id.equals(id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}
