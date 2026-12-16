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
  test("roles, cancellation and membership", async () => {
    const token = await invite("VIEWER");
    const edit = await invite("EDITOR");
    expect(token).not.toBe(edit);
    await manage(db, editor, "joinList", {token, role: "EDITOR"});
    expect((await list.collection("members").doc(editor).get()).get("role")).toBe("VIEWER");
    await expect(manage(db, editor, "joinList", {token})).rejects.toThrow("ALREADY_MEMBER");
    await manage(db, owner, "removeMember", {listId, memberUid: editor});
    await manage(db, owner, "cancelInviteLink", {listId, role: "VIEWER"});
    await expect(manage(db, editor, "joinList", {token})).rejects.toThrow("LINK_CANCELLED");
    await manage(db, editor, "joinList", {token: edit});
    expect((await list.collection("members").doc(editor).get()).get("role")).toBe("EDITOR");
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
