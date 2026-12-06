import {CHAIN_IDS, ChainBreakdown, ChainId, MissingItem, PricedItem} from "../models";

/**
 * Le calcul de compareBasket (apiyon 3.4, docs/api-spec.md), sans accès à Firestore :
 * il reçoit la liste, les prix du catalogue et les enseignes disponibles, et renvoie le résultat.
 * C'est la partie qu'on teste sur des résultats calculés à la main (functions/test/fixtures.ts).
 */

/** Un article de la liste de courses. */
export interface BasketItem {
  barcode: string;
  name: string;
  quantity: number;
}

/** Prix unitaire en shekels par enseigne, pour chaque code-barres du catalogue. */
export type CatalogPrices = Map<string, Partial<Record<ChainId, number>>>;

export interface Computation {
  /** Nombre d'articles du panier commun (vendus dans toutes les enseignes disponibles). */
  commonItems: number;
  /** Articles absents d'au moins une enseigne disponible : ils ne sont pas comptés dans les totaux. */
  missingItems: MissingItem[];
  /** Coût du panier commun dans chaque enseigne disponible, en shekels. */
  totals: Partial<Record<ChainId, number>>;
  /** L'enseigne la moins chère (la première en cas d'égalité), ou null s'il n'y a pas de panier commun. */
  cheapestChain: ChainId | null;
  /** Toutes les enseignes au total minimal : en cas d'égalité, toutes sont « les moins chères ». */
  cheapestChains: ChainId[];
  /** Enseignes sans aucun prix (collecte échouée) : exclues du panier commun. */
  unavailableChains: ChainId[];
  /** Mode BUDGET : budget moins le total, par enseigne (négatif = dépassement) ; null en mode LIST. */
  budgetLeft: Partial<Record<ChainId, number>> | null;
  /** Détail des articles du panier commun, par enseigne. */
  breakdown: Partial<Record<ChainId, ChainBreakdown>>;
}

/** Shekels → agorot (entiers) : 6.90 × 100 vaut 690.0000000000001 en virgule flottante, d'où l'arrondi. */
const toAgorot = (shekels: number): number => Math.round(shekels * 100);

/** Agorot → shekels. */
const toShekels = (agorot: number): number => agorot / 100;

/**
 * Calcule le résultat d'une comparaison.
 *
 * @param items les articles de la liste (code-barres, nom, quantité)
 * @param catalog prix du catalogue par code-barres ; un code-barres absent = produit inconnu
 * @param availableChains les enseignes qui ont des prix ; les autres sont « indisponibles »
 * @param budget le budget en shekels (mode BUDGET) ou null (mode LIST)
 */
export function computeComparison(
  items: BasketItem[],
  catalog: CatalogPrices,
  availableChains: ChainId[],
  budget: number | null,
): Computation {
  // On garde l'ordre fixe des enseignes de l'apiyon, quel que soit l'ordre reçu.
  const available = CHAIN_IDS.filter((chain) => availableChains.includes(chain));
  const unavailableChains = CHAIN_IDS.filter((chain) => !available.includes(chain));

  // 1. Panier commun : articles trouvés dans toutes les enseignes disponibles.
  const common: BasketItem[] = [];
  const missingItems: MissingItem[] = [];
  for (const item of items) {
    const prices = catalog.get(item.barcode) ?? {};
    const foundIn = available.filter((chain) => prices[chain] !== undefined);
    if (available.length > 0 && foundIn.length === available.length) common.push(item);
    else missingItems.push({barcode: item.barcode, name: item.name, quantity: item.quantity, foundIn});
  }

  // 2. T(r) = somme(quantité × prix) pour chaque enseigne, en agorot.
  const totalsAgorot: Partial<Record<ChainId, number>> = {};
  const breakdown: Partial<Record<ChainId, ChainBreakdown>> = {};
  for (const chain of available) {
    const lines: PricedItem[] = common.map((item) => {
      const unitPrice = catalog.get(item.barcode)?.[chain] ?? 0;
      return {
        barcode: item.barcode,
        name: item.name,
        quantity: item.quantity,
        unitPrice,
        cost: toShekels(toAgorot(unitPrice) * item.quantity),
      };
    });
    const total = common.reduce(
      (sum, item) => sum + toAgorot(catalog.get(item.barcode)?.[chain] ?? 0) * item.quantity, 0);
    totalsAgorot[chain] = total;
    breakdown[chain] = {items: lines, total: toShekels(total)};
  }

  // 3. Les moins chères : le total minimal ; en cas d'égalité, toutes.
  let cheapestChains: ChainId[] = [];
  if (common.length > 0 && available.length > 0) {
    const min = Math.min(...available.map((chain) => totalsAgorot[chain] as number));
    cheapestChains = available.filter((chain) => totalsAgorot[chain] === min);
  }

  // 4. Budget : budget - T(r), en agorot pour éviter les erreurs d'arrondi.
  let budgetLeft: Partial<Record<ChainId, number>> | null = null;
  if (budget !== null) {
    budgetLeft = {};
    for (const chain of available) {
      budgetLeft[chain] = toShekels(toAgorot(budget) - (totalsAgorot[chain] as number));
    }
  }

  const totals: Partial<Record<ChainId, number>> = {};
  for (const chain of available) totals[chain] = toShekels(totalsAgorot[chain] as number);

  return {
    commonItems: common.length,
    missingItems,
    totals,
    cheapestChain: cheapestChains[0] ?? null,
    cheapestChains,
    unavailableChains,
    budgetLeft,
    breakdown,
  };
}
