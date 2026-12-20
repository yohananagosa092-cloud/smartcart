import {initializeApp} from "firebase-admin/app";
import {getFirestore} from "firebase-admin/firestore";
import {manage} from "../src/sharing/manage";

jest.setTimeout(30_000);
const suite = process.env.FIRESTORE_EMULATOR_HOST ? describe : describe.skip;
suite("list sharing", () => {
  const db = getFirestore(initializeApp({projectId: "demo-smartcart"}, "sharing-tests"));
  const list = db.collection("shoppingLists").doc();
  const listId = list.id;
  const owner = "test-owner";
  const editor = "test-editor";
  const invite = async (role: string) => {
    const res = await manage(db, owner, "createInviteLink", {listId, role});
    return res.url!.split("/").pop()!;
  };
  beforeEach(async () => {
    await list.set({ownerUid: owner, name: "Test", memberUids: [owner], itemCount: 1});
    await list.collection("members").doc(owner).set({displayName: "Owner", role: "OWNER"});
    await db.doc("users/" + editor).set({email: "test@example.invalid", displayName: "Editor"});
  });
  test("only owners can delete or invite", async () => {
    await expect(manage(db, editor, "deleteList", {listId})).rejects.toThrow("NOT_OWNER");
    await expect(manage(db, editor, "createInviteLink", {listId})).rejects.toThrow("NOT_OWNER");
    await expect(manage(db, owner, "removeMember", {listId, memberUid: owner})).rejects.toThrow("CANNOT_REMOVE_OWNER");
  });
  // קישור אחד לכל רשימה, וכל מי שמצטרפת דרכו מקבלת הרשאת עריכה (האפיון, 6.8)
  test("one edit link per list, cancellation and membership", async () => {
    const token = await invite("VIEWER");
    // גם בקשה לתפקיד אחר מחזירה את אותו קישור
    expect(await invite("EDITOR")).toBe(token);
    await manage(db, editor, "joinList", {token});
    expect((await list.collection("members").doc(editor).get()).get("role")).toBe("EDITOR");
    await expect(manage(db, editor, "joinList", {token})).rejects.toThrow("ALREADY_MEMBER");
    await manage(db, owner, "removeMember", {listId, memberUid: editor});
    await manage(db, owner, "cancelInviteLink", {listId});
    await expect(manage(db, editor, "joinList", {token})).rejects.toThrow("LINK_CANCELLED");
  });
  // קישור ישן שנשמר עם תפקיד צפייה בלבד נותן היום הרשאת עריכה
  test("an old view-only link still gives edit rights", async () => {
    await db.doc("inviteLinks/old-viewer-link").set({listId, role: "VIEWER", active: true, listName: "Test"});
    await manage(db, editor, "joinList", {token: "old-viewer-link"});
    expect((await list.collection("members").doc(editor).get()).get("role")).toBe("EDITOR");
    await manage(db, owner, "removeMember", {listId, memberUid: editor});
  });
  test("delete removes children and revokes links", async () => {
    const token = await invite("EDITOR");
    const item = list.collection("items").doc();
    await item.set({name: "Milk"});
    await manage(db, owner, "deleteList", {listId});
    expect((await list.get()).exists).toBe(false);
    expect((await item.get()).exists).toBe(false);
    expect((await list.collection("members").get()).empty).toBe(true);
    await expect(manage(db, editor, "joinList", {token})).rejects.toThrow("LINK_CANCELLED");
  });
});
