/**
 * MeetPilot push notifications (Firebase Cloud Functions, 2nd gen).
 *
 *  - onMeetingCreated / onMeetingUpdated / onMeetingDeleted: tell the other group members
 *    when a meeting is added, moved or cancelled.
 *  - sendReminders: runs every minute and pushes "starting in 10 minutes" and "starting now"
 *    to everyone who should attend. The app skips a push if its own local alarm already fired.
 *
 * All messages are data-only, high priority, so the app builds the notification itself and
 * can sync the meeting and set its local alarms even when it is closed.
 */
const { onDocumentCreated, onDocumentUpdated, onDocumentDeleted } = require("firebase-functions/v2/firestore");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");

initializeApp();
const db = getFirestore();
const REGION = "us-central1";
const TIME_ZONE = "Africa/Lagos";

function label(m) {
  return m.title && m.title.trim() ? m.title.trim() : `Meet: ${m.code}`;
}

function when(ms) {
  return new Date(ms).toLocaleString("en-NG", {
    timeZone: TIME_ZONE,
    weekday: "short",
    day: "numeric",
    month: "short",
    hour: "numeric",
    minute: "2-digit",
    hour12: true,
  });
}

/** Collects the push tokens of the given users, remembering which user owns which token. */
async function tokensFor(userIds) {
  const owners = new Map(); // token -> userId
  const refs = userIds.map((id) => db.collection("users").doc(id));
  if (refs.length === 0) return owners;
  const docs = await db.getAll(...refs);
  for (const d of docs) {
    const tokens = (d.exists && d.data().tokens) || [];
    for (const t of tokens) owners.set(t, d.id);
  }
  return owners;
}

/** Sends one data message to many tokens and removes tokens that are no longer valid. */
async function send(owners, data) {
  const tokens = [...owners.keys()];
  if (tokens.length === 0) return;
  for (let i = 0; i < tokens.length; i += 500) {
    const batch = tokens.slice(i, i + 500);
    const res = await getMessaging().sendEachForMulticast({
      tokens: batch,
      data,
      android: { priority: "high", ttl: 60 * 60 * 1000 },
    });
    const stale = [];
    res.responses.forEach((r, idx) => {
      const code = r.error && r.error.code;
      if (code === "messaging/registration-token-not-registered" || code === "messaging/invalid-registration-token") {
        stale.push(batch[idx]);
      }
    });
    await Promise.all(
      stale.map((t) =>
        db.collection("users").doc(owners.get(t)).set({ tokens: FieldValue.arrayRemove(t) }, { merge: true })
      )
    );
  }
}

async function groupMemberIds(groupId) {
  const g = await db.collection("groups").doc(groupId).get();
  return g.exists ? g.data().memberIds || [] : [];
}

async function notifyGroup(meetingId, m, type, title, body) {
  if (!m.groupId) return;
  const members = (await groupMemberIds(m.groupId)).filter((id) => id !== m.ownerId);
  const owners = await tokensFor(members);
  await send(owners, {
    type,
    meetingId,
    title,
    body,
    link: m.link || "",
  });
}

exports.onMeetingCreated = onDocumentCreated({ document: "meetings/{id}", region: REGION }, async (event) => {
  const m = event.data.data();
  if (!m.groupId) return;
  const group = await db.collection("groups").doc(m.groupId).get();
  const groupName = group.exists ? group.data().name : "your group";
  await notifyGroup(
    event.params.id,
    m,
    "new_meeting",
    `New meeting in ${groupName}`,
    `${label(m)} starts ${when(m.startMillis)}. Added by ${m.ownerName || "a member"}.`
  );
});

exports.onMeetingUpdated = onDocumentUpdated({ document: "meetings/{id}", region: REGION }, async (event) => {
  const before = event.data.before.data();
  const after = event.data.after.data();
  if (!after.groupId) return;
  if (before.startMillis === after.startMillis && before.title === after.title) return;
  const moved = before.startMillis !== after.startMillis;
  await notifyGroup(
    event.params.id,
    after,
    "meeting_updated",
    moved ? "Meeting time changed" : "Meeting renamed",
    moved
      ? `${label(after)} now starts ${when(after.startMillis)}.`
      : `${label(before)} is now called ${label(after)}.`
  );
});

exports.onMeetingDeleted = onDocumentDeleted({ document: "meetings/{id}", region: REGION }, async (event) => {
  const m = event.data.data();
  if (!m.groupId) return;
  // Skip when the whole group was deleted: members no longer have a group to be told about.
  const group = await db.collection("groups").doc(m.groupId).get();
  if (!group.exists) return;
  await notifyGroup(
    event.params.id,
    m,
    "meeting_cancelled",
    "Meeting cancelled",
    `${label(m)} (${when(m.startMillis)}) was cancelled.`
  );
});

/** Every minute: remind people about meetings that start in 10 minutes and right now. */
exports.sendReminders = onSchedule({ schedule: "every 1 minutes", region: REGION, timeZone: TIME_ZONE }, async () => {
  const now = Date.now();
  const slots = [
    { minutes: 10, from: now + 10 * 60000, to: now + 11 * 60000 },
    { minutes: 0, from: now, to: now + 60000 },
  ];
  for (const slot of slots) {
    const snap = await db
      .collection("meetings")
      .where("startMillis", ">=", slot.from)
      .where("startMillis", "<", slot.to)
      .get();
    for (const doc of snap.docs) {
      const m = doc.data();
      const audience = new Set([m.ownerId]);
      if (m.groupId) (await groupMemberIds(m.groupId)).forEach((id) => audience.add(id));
      const owners = await tokensFor([...audience]);
      await send(owners, {
        type: "reminder",
        meetingId: doc.id,
        minutes: String(slot.minutes),
        label: label(m),
        link: m.link || "",
      });
    }
  }
});
