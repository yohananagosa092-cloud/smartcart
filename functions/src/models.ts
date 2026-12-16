/**
 * Firestore data model (task 7).
 * Source of truth for field names and types: docs/data-model.md.
 */
import type {Timestamp} from "firebase-admin/firestore";

// ---------- Constants ----------

export const CHAIN_IDS = [
  "ramiLevy",
  "shufersal",
  "yochananof",
  "chatziHinam",
  "osherAd",
] as const;
export type ChainId = (typeof CHAIN_IDS)[number];

export const COLLECTIONS = {
  users: "users",
  shoppingLists: "shoppingLists",
  items: "items",
  members: "members",
  inviteLinks: "inviteLinks",
  products: "products",
  chains: "chains",
  snapshot: "snapshot",
  comparisons: "comparisons",
  ingestionRuns: "ingestionRuns",
} as const;

export const LIMITS = {
  displayNameMin: 2,
  displayNameMax: 40,
  listNameMin: 1,
  listNameMax: 40,
  quantityMin: 1,
  quantityMax: 999,
  budgetMin: 1,
  budgetMax: 10000,
  searchMinChars: 2,
  searchMaxResults: 20,
} as const;

// ---------- users/{uid} ----------

export interface UserDoc {
  email: string; // lower-case
  displayName: string;
  createdAt: Timestamp;
  comparisonCount: number; // written by compareBasket only
}

// ---------- shoppingLists/{listId} ----------

export interface ShoppingListDoc {
  name: string;
  ownerUid: string;
  memberUids: string[]; // includes ownerUid
  lastBudget: number | null; // whole ₪, 1–10,000; null after a LIST comparison
  inviteToken: string | null; // token of the active inviteLinks doc
  itemCount: number; // written by onItemWritten
  createdAt: Timestamp;
  updatedAt: Timestamp;
  lastComparisonId: string | null;
  lastCheapestChain: ChainId | null;
  lastCheapestTotal: number | null;
}

// ---------- shoppingLists/{listId}/items/{itemId} ----------

export interface ItemDoc {
  barcode: string; // always present
  name: string;
  quantity: number; // integer 1–999
  note: string; // "" when empty
  addedBy: string; // uid
  addedAt: Timestamp;
  updatedAt: Timestamp;
}

// ---------- shoppingLists/{listId}/members/{uid} ----------

export type MemberRole = "OWNER" | "EDITOR" | "VIEWER";

export interface MemberDoc {
  role: MemberRole;
  displayName: string;
  email: string;
  joinedAt: Timestamp;
}

// ---------- inviteLinks/{token} ----------

export interface InviteLinkDoc {
  listId: string;
  listName: string; // copy: the invitee cannot read the list yet
  ownerName: string;
  itemCount: number;
  memberNames: string[];
  createdAt: Timestamp;
  active: boolean;
}

// ---------- products/{barcode} ----------

export interface ChainPrice {
  price: number; // unit price, ₪
  updatedAt: Timestamp;
}

export interface ProductDoc {
  name: string;
  brand: string;
  unitDescription: string; // e.g. "1 ליטר"
  searchPrefixes: string[];
  prices: Partial<Record<ChainId, ChainPrice>>;
}

// ---------- chains/{chainId} ----------

export type RunStatus = "SUCCESS" | "FAILED";

export interface ChainDoc {
  displayName: string;
  referenceStoreId: string;
  lastSuccessAt: Timestamp | null;
  lastStatus: RunStatus | null;
  itemCount: number;
}

/** chains/{chainId}/snapshot/latest */
export interface ChainSnapshotDoc {
  runId: string;
  /** JSON string of Record<barcode, PriceSnapshotEntry>. */
  priceMap: string;
}

export interface PriceSnapshotEntry {
  price: number;
}

// ---------- comparisons/{id} ----------

export type ComparisonStatus = "PENDING" | "RUNNING" | "DONE" | "FAILED";

/**
 * Progress step shown on screen 12 (spec §14.2: DONE has step 5):
 * 0 created, 1 reading list, 2 fetching prices, 3 computing chain totals,
 * 4 saving result, 5 done.
 */
export type ComparisonStep = 0 | 1 | 2 | 3 | 4 | 5;

export type ComparisonMode = "LIST" | "BUDGET";

export interface MissingItem {
  barcode: string;
  name: string;
  quantity: number;
  foundIn: ChainId[];
}

export interface PricedItem {
  barcode: string;
  name: string;
  quantity: number;
  unitPrice: number;
  cost: number; // unitPrice × quantity
}

export interface ChainBreakdown {
  items: PricedItem[];
  total: number;
}

export interface ComparisonResult {
  commonItems: number;
  missingItems: MissingItem[];
  totals: Partial<Record<ChainId, number>>;
  /** La moins chère (la première en cas d'égalité) ; null s'il n'y a aucun article dans le panier commun. */
  cheapestChain: ChainId | null;
  /** Toutes les enseignes au total minimal : en cas d'égalité, toutes sont « les moins chères ». */
  cheapestChains: ChainId[];
  /** Enseignes sans prix (collecte échouée) : exclues du panier commun et des totaux. */
  unavailableChains: ChainId[];
  /** Per chain: budget - total (negative = over budget). null when mode is LIST. */
  budgetLeft: Partial<Record<ChainId, number>> | null;
  breakdown: Partial<Record<ChainId, ChainBreakdown>>;
  pricesUpdatedAt: Partial<Record<ChainId, Timestamp>>;
}

export interface ComparisonDoc {
  listId: string;
  requestedBy: string;
  mode: ComparisonMode;
  budget: number | null; // required when mode is BUDGET
  status: ComparisonStatus;
  step: ComparisonStep;
  result: ComparisonResult | null;
  error: string | null; // error code when FAILED
  computeTimeMs: number | null;
  createdAt: Timestamp;
}

// ---------- ingestionRuns/{id} ----------

export interface IngestionRunDoc {
  chainId: ChainId;
  startedAt: Timestamp;
  finishedAt: Timestamp | null;
  status: RunStatus;
  itemCount: number;
  error: string | null;
}
