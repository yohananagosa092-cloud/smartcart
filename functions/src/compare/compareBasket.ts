import {Firestore, FieldValue, Timestamp} from "firebase-admin/firestore";
import {CHAIN_IDS, COLLECTIONS, ChainId, ComparisonResult, LIMITS} from "../models";
import {BasketItem, CatalogPrices, computeComparison} from "./computeComparison";

/** Combien de documents products on lit d'un coup. */
const READ_CHUNK = 300;

/** Codes d'erreur des fonctions callable (les mêmes que HttpsError). */
export type CompareErrorCode =
  "unauthenticated" | "invalid-argument" | "permission-denied" | "failed-precondition" | "internal";

/**
 * Erreur de compareBasket : un code général et la raison précise (details.reason, docs/api-spec.md).
 * compareBasketFunction.ts la transforme en HttpsError ; ici on évite d'importer firebase-functions
 * pour que cette logique reste testable avec Jest.
 */
export class CompareError extends Error {
  constructor(readonly code: CompareErrorCode, message: string, readonly reason?: string) {
    super(message);
    this.name = "CompareError";
  }
}

export interface CompareInput {
  listId?: unknown;
  comparisonId?: unknown;
}

export interface CompareOutput {
  comparisonId: string;
  status: "DONE";
}

/** Budget valide : nombre entier entre 1 et 10 000. */
export function isValidBudget(budget: unknown): budget is number {
  return typeof budget === "number" && Number.isInteger(budget) &&
    budget >= LIMITS.budgetMin && budget <= LIMITS.budgetMax;
}

/**
 * compareBasket (tâche 32, docs/api-spec.md) : calcule le coût de la liste dans chaque enseigne.
 *
 * Contrôles dans l'ordre du cahier des charges :
 *  1. l'appelante est connectée ;
 *  2. comparisons/{comparisonId} existe, requestedBy = l'appelante, même listId, statut PENDING ;
 *  3. l'appelante figure dans memberUids de la liste (NOT_MEMBER) ;
 *  4. la liste n'est pas vide (LIST_EMPTY) ;
 *  5. mode LIST ou BUDGET, et budget entier de 1 à 10 000 en mode BUDGET (INVALID_BUDGET).
 * Ensuite : RUNNING, étapes 1 à 4, puis DONE (étape 5) avec le résultat, la dernière comparaison
 * de la liste et le compteur de l'utilisatrice. En cas d'erreur de calcul : FAILED + error.
 */
export async function runCompareBasket(
  db: Firestore,
  uid: string | undefined,
  data: CompareInput | undefined,
): Promise<CompareOutput> {
  if (!uid) throw new CompareError("unauthenticated", "Sign in to compare", "UNAUTHENTICATED");
  const listId = data?.listId;
  const comparisonId = data?.comparisonId;
  if (typeof listId !== "string" || listId === "" || typeof comparisonId !== "string" || comparisonId === "") {
    throw new CompareError("invalid-argument", "listId and comparisonId are required", "INVALID_ARGUMENT");
  }

  const comparisonRef = db.collection(COLLECTIONS.comparisons).doc(comparisonId);
  const listRef = db.collection(COLLECTIONS.shoppingLists).doc(listId);

  // 2. Le document de comparaison.
  const comparison = await comparisonRef.get();
  if (!comparison.exists || comparison.get("requestedBy") !== uid ||
      comparison.get("listId") !== listId || comparison.get("status") !== "PENDING") {
    throw new CompareError("invalid-argument", "Comparison not found or not pending", "INVALID_COMPARISON");
  }

  // 3. Appartenance à la liste. Une liste inexistante donne la même erreur : on ne révèle rien.
  const list = await listRef.get();
  const memberUids = list.get("memberUids");
  if (!list.exists || !Array.isArray(memberUids) || !memberUids.includes(uid)) {
    throw new CompareError("permission-denied", "Not a member of this list", "NOT_MEMBER");
  }

  // 4. Liste non vide.
  const itemDocs = await listRef.collection(COLLECTIONS.items).get();
  // Free-text rows have no catalog price and cannot form a basket on their own.
  const catalogItems = itemDocs.docs.filter((doc) => doc.get("barcode") !== "");
  if (catalogItems.length === 0) {
    await markFailed(comparisonRef, "LIST_EMPTY");
    throw new CompareError("failed-precondition", "The list has no items", "LIST_EMPTY");
  }

  // 5. Mode et budget.
  const mode = comparison.get("mode");
  const rawBudget = comparison.get("budget") ?? null;
  if (mode !== "LIST" && mode !== "BUDGET") {
    await markFailed(comparisonRef, "INVALID_BUDGET");
    throw new CompareError("invalid-argument", "mode must be LIST or BUDGET", "INVALID_BUDGET");
  }
  if (mode === "BUDGET" && !isValidBudget(rawBudget)) {
    await markFailed(comparisonRef, "INVALID_BUDGET");
    throw new CompareError("invalid-argument", "budget must be a whole number from 1 to 10000", "INVALID_BUDGET");
  }
  const budget: number | null = mode === "BUDGET" ? (rawBudget as number) : null;

  // On « réserve » la comparaison (PENDING -> RUNNING) : deux appels en même temps ne la calculent pas deux fois.
  const startedAt = Date.now();
  await db.runTransaction(async (tx) => {
    const fresh = await tx.get(comparisonRef);
    if (fresh.get("status") !== "PENDING") {
      throw new CompareError("invalid-argument", "Comparison is not pending", "INVALID_COMPARISON");
    }
    tx.update(comparisonRef, {status: "RUNNING", step: 1});
  });

  try {
    // Étape 1 : lecture de la liste.
    const items: BasketItem[] = catalogItems.map((doc) => ({
      barcode: String(doc.get("barcode")),
      name: String(doc.get("name") ?? ""),
      quantity: Number(doc.get("quantity")),
    }));
    // Étape 2 : prix du catalogue et état des enseignes.
    await comparisonRef.update({step: 2});
    const catalog = await loadCatalog(db, items.map((item) => item.barcode));
    const chains = await loadChains(db);

    // Étape 3 : calcul du coût du panier.
    await comparisonRef.update({step: 3});
    const computed = computeComparison(items, catalog, chains.available, budget);

    // Étape 4 : sauvegarde. La date de mise à jour de chaque enseigne vient de chains/{id}.lastSuccessAt.
    await comparisonRef.update({step: 4});
    const pricesUpdatedAt: Partial<Record<ChainId, Timestamp>> = {};
    for (const chain of chains.available) {
      const updatedAt = chains.lastSuccessAt[chain];
      if (updatedAt) pricesUpdatedAt[chain] = updatedAt;
    }
    const result: ComparisonResult = {
      commonItems: computed.commonItems,
      missingItems: computed.missingItems,
      totals: computed.totals,
      cheapestChain: computed.cheapestChain,
      cheapestChains: computed.cheapestChains,
      unavailableChains: computed.unavailableChains,
      budgetLeft: computed.budgetLeft,
      breakdown: computed.breakdown,
      pricesUpdatedAt,
    };
    const cheapestTotal = computed.cheapestChain ? computed.totals[computed.cheapestChain] ?? null : null;

    // Étape 5 : en une transaction, la comparaison, la dernière comparaison de la liste et le compteur.
    await db.runTransaction(async (tx) => {
      const userRef = db.collection(COLLECTIONS.users).doc(uid);
      const [listNow, userNow] = await Promise.all([tx.get(listRef), tx.get(userRef)]);
      tx.update(comparisonRef, {
        status: "DONE", step: 5, result, error: null, computeTimeMs: Date.now() - startedAt,
      });
      // La liste a pu être supprimée pendant le calcul : on ne la recrée pas.
      if (listNow.exists) {
        tx.update(listRef, {
          lastComparisonId: comparisonId,
          lastCheapestChain: computed.cheapestChain,
          lastCheapestTotal: cheapestTotal,
          ...(budget !== null && {lastBudget: budget}),
        });
      }
      if (userNow.exists) tx.update(userRef, {comparisonCount: FieldValue.increment(1)});
    });
  } catch (err) {
    await markFailed(comparisonRef, "INTERNAL").catch(() => undefined);
    if (err instanceof CompareError) throw err;
    throw new CompareError("internal", "Comparison failed", "INTERNAL");
  }

  return {comparisonId, status: "DONE"};
}

/** Marque la comparaison FAILED avec la raison (l'écran 12 affiche alors l'erreur). */
async function markFailed(
  ref: FirebaseFirestore.DocumentReference,
  reason: string,
): Promise<void> {
  await ref.update({status: "FAILED", error: reason});
}

/** Prix par code-barres, en lisant les documents products par groupes. */
async function loadCatalog(db: Firestore, barcodes: string[]): Promise<CatalogPrices> {
  const catalog: CatalogPrices = new Map();
  const unique = [...new Set(barcodes)];
  const products = db.collection(COLLECTIONS.products);
  for (let i = 0; i < unique.length; i += READ_CHUNK) {
    const refs = unique.slice(i, i + READ_CHUNK).map((barcode) => products.doc(barcode));
    for (const snap of await db.getAll(...refs)) {
      if (!snap.exists) continue;
      const prices: Partial<Record<ChainId, number>> = {};
      const raw = (snap.get("prices") ?? {}) as Record<string, {price?: unknown}>;
      for (const chain of CHAIN_IDS) {
        const price = raw[chain]?.price;
        if (typeof price === "number" && Number.isFinite(price)) prices[chain] = price;
      }
      catalog.set(snap.id, prices);
    }
  }
  return catalog;
}

/**
 * Enseignes disponibles : celles dont la collecte a déjà réussi au moins une fois (lastSuccessAt).
 * Une enseigne dont la collecte échoue toujours est « indisponible » et sort du panier commun.
 */
async function loadChains(db: Firestore): Promise<{
  available: ChainId[];
  lastSuccessAt: Partial<Record<ChainId, Timestamp>>;
}> {
  const lastSuccessAt: Partial<Record<ChainId, Timestamp>> = {};
  const refs = CHAIN_IDS.map((chain) => db.collection(COLLECTIONS.chains).doc(chain));
  for (const snap of await db.getAll(...refs)) {
    const at = snap.exists ? snap.get("lastSuccessAt") : null;
    if (at instanceof Timestamp) lastSuccessAt[snap.id as ChainId] = at;
  }
  return {available: CHAIN_IDS.filter((chain) => lastSuccessAt[chain] !== undefined), lastSuccessAt};
}
