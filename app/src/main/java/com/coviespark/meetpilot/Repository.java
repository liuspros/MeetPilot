package com.coviespark.meetpilot;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.MutableLiveData;

import com.google.android.gms.tasks.Continuation;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;
import com.google.firebase.messaging.FirebaseMessaging;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Everything that talks to Firebase: meetings, groups, push tokens and sign-out.
 *
 * Firestore keeps a local copy and delivers changes instantly, even offline, so the UI just
 * observes {@link #meetings} and {@link #groups}. Every time the meeting list changes, local
 * alarms are updated too, so reminders keep working without a network connection.
 */
public final class Repository {

    private static final String PERSONAL = "_personal";
    private static final long KEEP_AFTER_START_MS = 3 * 60 * 60 * 1000L;
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private static Repository instance;

    public static synchronized Repository get(Context context) {
        if (instance == null) {
            instance = new Repository(context.getApplicationContext());
        }
        return instance;
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());

    public final MutableLiveData<List<Meeting>> meetings = new MutableLiveData<>(new ArrayList<Meeting>());
    public final MutableLiveData<List<Group>> groups = new MutableLiveData<>(new ArrayList<Group>());

    private String uid;
    private ListenerRegistration personalReg;
    private ListenerRegistration groupsReg;
    private final Map<String, ListenerRegistration> groupMeetingRegs = new HashMap<>();
    private final Map<String, List<Meeting>> sources = new HashMap<>();
    private final Map<String, Group> groupById = new HashMap<>();
    private boolean groupsLoaded;
    private Map<String, Meeting> lastPublished = new HashMap<>();

    private Repository(Context app) {
        this.app = app;
    }

    private static FirebaseFirestore db() {
        return FirebaseFirestore.getInstance();
    }

    // ------------------------------------------------------------------ session

    /** Starts listening for the signed-in user's data. Safe to call many times, from any thread. */
    public void start() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    start();
                }
            });
            return;
        }
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || user.getUid().equals(uid)) {
            return;
        }
        detach();
        uid = user.getUid();
        lastPublished = toMap(MeetingStore.load(app));
        migrateLegacyMeetings();
        saveUserProfile(user);
        registerToken();
        attach();
    }

    private void attach() {
        personalReg = db().collection("meetings").whereEqualTo("ownerId", uid)
                .addSnapshotListener((snap, e) -> {
                    sources.put(PERSONAL, parseMeetings(snap));
                    publishIfReady();
                });
        groupsReg = db().collection("groups").whereArrayContains("memberIds", uid)
                .addSnapshotListener((snap, e) -> {
                    groupById.clear();
                    List<Group> list = new ArrayList<>();
                    if (snap != null) {
                        for (DocumentSnapshot d : snap.getDocuments()) {
                            Group g = parseGroup(d);
                            list.add(g);
                            groupById.put(g.id, g);
                        }
                    }
                    Collections.sort(list, new Comparator<Group>() {
                        @Override
                        public int compare(Group a, Group b) {
                            return a.name.compareToIgnoreCase(b.name);
                        }
                    });
                    groupsLoaded = true;
                    syncGroupListeners();
                    groups.setValue(list);
                    publishIfReady();
                });
    }

    private void detach() {
        if (personalReg != null) {
            personalReg.remove();
            personalReg = null;
        }
        if (groupsReg != null) {
            groupsReg.remove();
            groupsReg = null;
        }
        for (ListenerRegistration r : groupMeetingRegs.values()) {
            r.remove();
        }
        groupMeetingRegs.clear();
        sources.clear();
        groupById.clear();
        groupsLoaded = false;
        lastPublished = new HashMap<>();
        uid = null;
        meetings.setValue(new ArrayList<Meeting>());
        groups.setValue(new ArrayList<Group>());
    }

    private void syncGroupListeners() {
        Iterator<Map.Entry<String, ListenerRegistration>> it = groupMeetingRegs.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, ListenerRegistration> entry = it.next();
            if (!groupById.containsKey(entry.getKey())) {
                entry.getValue().remove();
                sources.remove(entry.getKey());
                it.remove();
            }
        }
        for (String gid : groupById.keySet()) {
            if (groupMeetingRegs.containsKey(gid)) {
                continue;
            }
            final String groupId = gid;
            groupMeetingRegs.put(groupId, db().collection("meetings")
                    .whereEqualTo("groupId", groupId)
                    .addSnapshotListener((snap, e) -> {
                        sources.put(groupId, parseMeetings(snap));
                        publishIfReady();
                    }));
        }
    }

    /** Publishes only when every listener has delivered once, so alarms are never cancelled by a partial list. */
    private void publishIfReady() {
        if (uid == null || !groupsLoaded || !sources.containsKey(PERSONAL)) {
            return;
        }
        for (String gid : groupById.keySet()) {
            if (!sources.containsKey(gid)) {
                return;
            }
        }
        publish();
    }

    private void publish() {
        Map<String, Meeting> merged = new HashMap<>();
        for (List<Meeting> list : sources.values()) {
            for (Meeting m : list) {
                merged.put(m.id, m);
            }
        }
        long cutoff = System.currentTimeMillis() - KEEP_AFTER_START_MS;
        List<Meeting> out = new ArrayList<>();
        for (Meeting m : merged.values()) {
            if (m.startMillis >= cutoff) {
                Group g = groupById.get(m.groupId);
                out.add(m.withGroupName(g == null ? "" : g.name));
            }
        }
        MeetingStore.sort(out);
        syncAlarms(out);
        MeetingStore.save(app, out);
        meetings.setValue(out);
    }

    /** Adds, moves or removes local alarms so they match the meeting list. */
    private void syncAlarms(List<Meeting> now) {
        Map<String, Meeting> current = toMap(now);
        for (Meeting m : now) {
            Meeting before = lastPublished.get(m.id);
            if (before == null || !before.sameSchedule(m)) {
                ReminderScheduler.cancel(app, m);
                ReminderScheduler.schedule(app, m);
            }
        }
        for (Meeting old : lastPublished.values()) {
            if (!current.containsKey(old.id)) {
                ReminderScheduler.cancel(app, old);
            }
        }
        lastPublished = current;
    }

    private static Map<String, Meeting> toMap(List<Meeting> list) {
        Map<String, Meeting> map = new HashMap<>();
        for (Meeting m : list) {
            map.put(m.id, m);
        }
        return map;
    }

    // ------------------------------------------------------------------ parsing

    private static String str(String s) {
        return s == null ? "" : s;
    }

    private List<Meeting> parseMeetings(QuerySnapshot snap) {
        List<Meeting> list = new ArrayList<>();
        if (snap == null) {
            return list;
        }
        for (DocumentSnapshot d : snap.getDocuments()) {
            String link = d.getString("link");
            String code = d.getString("code");
            Long start = d.getLong("startMillis");
            if (link == null || code == null || start == null) {
                continue;
            }
            list.add(new Meeting(d.getId(), link, code, start, str(d.getString("title")),
                    str(d.getString("ownerId")), str(d.getString("ownerName")),
                    str(d.getString("groupId")), ""));
        }
        return list;
    }

    @SuppressWarnings("unchecked")
    private Group parseGroup(DocumentSnapshot d) {
        List<String> memberIds = new ArrayList<>();
        Object ids = d.get("memberIds");
        if (ids instanceof List) {
            for (Object o : (List<Object>) ids) {
                if (o != null) {
                    memberIds.add(o.toString());
                }
            }
        }
        Map<String, String> members = new HashMap<>();
        Object names = d.get("members");
        if (names instanceof Map) {
            for (Map.Entry<String, Object> e : ((Map<String, Object>) names).entrySet()) {
                members.put(e.getKey(), e.getValue() == null ? "" : e.getValue().toString());
            }
        }
        return new Group(d.getId(), str(d.getString("name")), str(d.getString("code")),
                str(d.getString("ownerId")), memberIds, members);
    }

    // ------------------------------------------------------------------ user

    public String currentUid() {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        return u == null ? null : u.getUid();
    }

    public String displayName() {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        if (u == null) {
            return "";
        }
        String name = u.getDisplayName();
        if (name != null && !name.trim().isEmpty()) {
            return name.trim();
        }
        String email = u.getEmail();
        if (email != null && email.contains("@")) {
            return email.substring(0, email.indexOf('@'));
        }
        return "there";
    }

    private void saveUserProfile(FirebaseUser user) {
        Map<String, Object> data = new HashMap<>();
        data.put("name", displayName());
        data.put("email", user.getEmail() == null ? "" : user.getEmail());
        data.put("updatedAt", FieldValue.serverTimestamp());
        db().collection("users").document(user.getUid()).set(data, SetOptions.merge());
    }

    /** Stores this phone's push token so the server can notify the user. */
    public void registerToken() {
        FirebaseMessaging.getInstance().getToken().addOnSuccessListener(this::saveToken);
    }

    public void saveToken(String token) {
        String id = currentUid();
        if (id == null || token == null) {
            return;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("tokens", FieldValue.arrayUnion(token));
        db().collection("users").document(id).set(data, SetOptions.merge());
    }

    /** Removes this phone's push token, clears local data and signs out. */
    public void signOut(final Runnable done) {
        final String id = currentUid();
        final AtomicBoolean finished = new AtomicBoolean(false);
        final Runnable finish = new Runnable() {
            @Override
            public void run() {
                if (!finished.compareAndSet(false, true)) {
                    return;
                }
                for (Meeting m : MeetingStore.load(app)) {
                    ReminderScheduler.cancel(app, m);
                }
                MeetingStore.clear(app);
                detach();
                FirebaseAuth.getInstance().signOut();
                done.run();
            }
        };
        // Never leave the user stuck if the network is down.
        main.postDelayed(finish, 2500);
        if (id == null) {
            finish.run();
            return;
        }
        FirebaseMessaging.getInstance().getToken().addOnCompleteListener(t -> {
            if (t.isSuccessful() && t.getResult() != null) {
                Map<String, Object> data = new HashMap<>();
                data.put("tokens", FieldValue.arrayRemove(t.getResult()));
                db().collection("users").document(id).set(data, SetOptions.merge())
                        .addOnCompleteListener(x -> finish.run());
            } else {
                finish.run();
            }
        });
    }

    /** Meetings saved by version 0.3 (on this phone only) are uploaded once after the first sign-in. */
    private void migrateLegacyMeetings() {
        List<Meeting> cached = MeetingStore.load(app);
        List<Meeting> keep = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Meeting m : cached) {
            if (!m.ownerId.isEmpty()) {
                keep.add(m);
                continue;
            }
            ReminderScheduler.cancel(app, m);
            if (m.startMillis > now) {
                addMeeting(m.link, m.code, m.startMillis, m.title, null);
            }
        }
        if (keep.size() != cached.size()) {
            MeetingStore.save(app, keep);
            lastPublished = toMap(keep);
        }
    }

    // ------------------------------------------------------------------ meetings

    public Group findGroup(String groupId) {
        return groupById.get(groupId);
    }

    public Task<Void> addMeeting(String link, String code, long startMillis, String title, Group group) {
        String id = currentUid();
        if (id == null) {
            return Tasks.forException(new IllegalStateException("Not signed in."));
        }
        DocumentReference ref = db().collection("meetings").document();
        Map<String, Object> data = new HashMap<>();
        data.put("ownerId", id);
        data.put("ownerName", displayName());
        data.put("groupId", group == null ? "" : group.id);
        data.put("link", link);
        data.put("code", code);
        data.put("startMillis", startMillis);
        data.put("title", title == null ? "" : title.trim());
        data.put("createdAt", FieldValue.serverTimestamp());
        return ref.set(data);
    }

    public Task<Void> updateMeeting(Meeting meeting, String title, long startMillis) {
        return db().collection("meetings").document(meeting.id)
                .update("title", title.trim(), "startMillis", startMillis);
    }

    public Task<Void> deleteMeeting(Meeting meeting) {
        return db().collection("meetings").document(meeting.id).delete();
    }

    public boolean canManage(Meeting meeting) {
        String id = currentUid();
        if (id == null) {
            return false;
        }
        if (meeting.ownerId.equals(id)) {
            return true;
        }
        Group g = groupById.get(meeting.groupId);
        return g != null && g.ownerId.equals(id);
    }

    // ------------------------------------------------------------------ groups

    private static String randomCode() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            sb.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    public Task<Void> createGroup(String name) {
        return createGroupAttempt(name.trim(), 0);
    }

    private Task<Void> createGroupAttempt(final String name, final int attempt) {
        String id = currentUid();
        if (id == null) {
            return Tasks.forException(new IllegalStateException("Not signed in."));
        }
        String code = randomCode();
        DocumentReference groupRef = db().collection("groups").document();
        Map<String, Object> group = new HashMap<>();
        group.put("name", name);
        group.put("code", code);
        group.put("ownerId", id);
        group.put("memberIds", new ArrayList<>(Collections.singletonList(id)));
        Map<String, Object> members = new HashMap<>();
        members.put(id, displayName());
        group.put("members", members);
        group.put("createdAt", FieldValue.serverTimestamp());

        Map<String, Object> codeDoc = new HashMap<>();
        codeDoc.put("groupId", groupRef.getId());
        codeDoc.put("ownerId", id);

        WriteBatch batch = db().batch();
        batch.set(groupRef, group);
        batch.set(db().collection("groupCodes").document(code), codeDoc);
        return batch.commit().continueWithTask(new Continuation<Void, Task<Void>>() {
            @Override
            public Task<Void> then(Task<Void> task) {
                if (!task.isSuccessful() && attempt < 3) {
                    return createGroupAttempt(name, attempt + 1); // the code was already taken
                }
                return task;
            }
        });
    }

    public Task<Void> joinGroup(String rawCode) {
        final String id = currentUid();
        if (id == null) {
            return Tasks.forException(new IllegalStateException("Not signed in."));
        }
        final String code = rawCode.trim().toUpperCase(Locale.ROOT);
        final String name = displayName();
        return db().collection("groupCodes").document(code).get()
                .continueWithTask(new Continuation<DocumentSnapshot, Task<Void>>() {
                    @Override
                    public Task<Void> then(Task<DocumentSnapshot> task) {
                        DocumentSnapshot doc = task.getResult();
                        if (doc == null || !doc.exists()) {
                            throw new IllegalArgumentException("No group found with that code.");
                        }
                        String groupId = doc.getString("groupId");
                        if (groupId == null) {
                            throw new IllegalArgumentException("No group found with that code.");
                        }
                        if (groupById.containsKey(groupId)) {
                            throw new IllegalStateException("You are already in that group.");
                        }
                        return db().collection("groups").document(groupId).update(
                                "memberIds", FieldValue.arrayUnion(id),
                                "members." + id, name);
                    }
                });
    }

    public Task<Void> leaveGroup(Group group) {
        String id = currentUid();
        if (id == null) {
            return Tasks.forException(new IllegalStateException("Not signed in."));
        }
        return db().collection("groups").document(group.id).update(
                "memberIds", FieldValue.arrayRemove(id),
                "members." + id, FieldValue.delete());
    }

    /** Deletes the group, its invite code and every meeting shared with it. Owner only. */
    public Task<Void> deleteGroup(final Group group) {
        return db().collection("meetings").whereEqualTo("groupId", group.id).get()
                .continueWithTask(new Continuation<QuerySnapshot, Task<Void>>() {
                    @Override
                    public Task<Void> then(Task<QuerySnapshot> task) {
                        QuerySnapshot snap = task.getResult();
                        WriteBatch batch = db().batch();
                        if (snap != null) {
                            for (DocumentSnapshot d : snap.getDocuments()) {
                                batch.delete(d.getReference());
                            }
                        }
                        batch.delete(db().collection("groups").document(group.id));
                        batch.delete(db().collection("groupCodes").document(group.code));
                        return batch.commit();
                    }
                });
    }

    // ------------------------------------------------------------------ errors

    /** Turns a Firebase failure into a sentence a person can act on. */
    public static String friendlyError(Exception e) {
        if (e instanceof IllegalArgumentException || e instanceof IllegalStateException) {
            return e.getMessage();
        }
        if (e instanceof FirebaseFirestoreException) {
            FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) e).getCode();
            if (code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                return "No internet connection. Please try again.";
            }
            if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                return "You do not have permission to do that.";
            }
        }
        return "Something went wrong. Please try again.";
    }
}
