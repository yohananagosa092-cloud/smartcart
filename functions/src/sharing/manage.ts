import {FieldValue, Firestore} from "firebase-admin/firestore";
import {HttpsError, onCall} from "firebase-functions/https";
import {adminDb} from "../admin";

type Action = "createInviteLink" | "cancelInviteLink" | "joinList" | "removeMember" | "deleteList";
function deny(reason: string): never {
  throw new HttpsError("permission-denied", reason, {reason});
}
function id(value: unknown): string {
  if (typeof value !== "string" || !/^[a-zA-Z0-9_-]{1,128}$/.test(value)) {
    throw new HttpsError("invalid-argument", "Invalid identifier");
  }
  return value;
}

export async function manage(db: Firestore, uid: string | undefined, action: Action,
  input: Record<string, unknown>) {
  if (!uid) throw new HttpsError("unauthenticated", "Sign in first");
  const links = db.collection("inviteLinks");
  const lists = db.collection("shoppingLists");
  const stamp = FieldValue.serverTimestamp();
  const joining = action === "joinList";
  const result = await db.runTransaction(async tx => {
    const link = joining ? await tx.get(links.doc(id(input.token))) : null;
    if (link && !link.exists) deny("LINK_NOT_FOUND");
    if (link && !link.get("active")) deny("LINK_CANCELLED");
    const ref = lists.doc(id(link ? link.get("listId") : input.listId));
    const list = await tx.get(ref);
    if (!list.exists) deny(joining ? "LINK_NOT_FOUND" : "NOT_OWNER");
    const members = ref.collection("members");
    const owner = list.get("ownerUid");
    const uids: string[] = list.get("memberUids");
    if (link) {
      if (uids.includes(uid)) deny("ALREADY_MEMBER");
      const profile = await tx.get(db.doc("users/" + uid));
      if (!profile.exists) deny("MEMBER_NOT_FOUND");
      // כל מי שמצטרפת דרך קישור מקבלת הרשאת עריכה (האפיון, 6.8), גם אם בקישור ישן נשמר תפקיד אחר
      tx.set(members.doc(uid), {role: "EDITOR", displayName: profile.get("displayName"),
        email: profile.get("email"), joinedAt: stamp});
      tx.update(ref, {memberUids: FieldValue.arrayUnion(uid), updatedAt: stamp});
      return {listId: ref.id};
    }
    if (owner !== uid) deny("NOT_OWNER");
    if (action === "removeMember") {
      const member = id(input.memberUid);
      if (member === owner) deny("CANNOT_REMOVE_OWNER");
      if (!uids.includes(member)) deny("MEMBER_NOT_FOUND");
      tx.delete(members.doc(member));
      tx.update(ref, {memberUids: FieldValue.arrayRemove(member), updatedAt: stamp});
      return {removed: true};
    }
    // קישור הזמנה אחד לכל רשימה, תמיד לעריכה; פרמטר role שנשלח מגרסה ישנה של האפליקציה לא משנה כלום
    const role = "EDITOR";
    const active = (await tx.get(links.where("listId", "==", ref.id))).docs
      .filter(d => d.get("active"));
    if (action === "createInviteLink") {
      const people = (await tx.get(members)).docs;
      const target = active[0]?.ref ?? links.doc();
      const memberNames = people.map(d => d.get("displayName") ?? "");
      tx.set(target, {listId: ref.id, listName: list.get("name"), role, active: true,
        ownerName: people.find(d => d.id === uid)?.get("displayName") ?? "",
        itemCount: list.get("itemCount") ?? 0, memberNames, createdAt: active[0]?.get("createdAt") ?? stamp});
      tx.update(ref, {inviteToken: target.id});
      return {url: "https://" + (process.env.GCLOUD_PROJECT ?? process.env.GOOGLE_CLOUD_PROJECT ?? "demo-smartcart") + ".web.app/join/" + target.id};
    }
    for (const entry of active) tx.update(entry.ref, {active: false});
    if (action === "cancelInviteLink") {
      if (active.some(d => d.id === list.get("inviteToken"))) tx.update(ref, {inviteToken: null});
      return {cancelled: active.length > 0};
    }
    tx.delete(ref);
    return {deleted: true};
  });
  if ("deleted" in result) {
    const ref = lists.doc(id(input.listId));
    await Promise.all(["items", "members"].map(name => db.recursiveDelete(ref.collection(name))));
  }
  return result;
}

function callable(action: Action) {
  return onCall({region: "europe-west1"}, request =>
    manage(adminDb(), request.auth?.uid, action, request.data ?? {}));
}
export const createInviteLink = callable("createInviteLink");
export const cancelInviteLink = callable("cancelInviteLink");
export const joinList = callable("joinList");
export const removeMember = callable("removeMember");
export const deleteList = callable("deleteList");
