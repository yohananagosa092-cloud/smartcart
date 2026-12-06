import {HttpsError, onCall} from "firebase-functions/https";
import * as logger from "firebase-functions/logger";
import {adminDb} from "../admin";
import {CompareError, CompareInput, runCompareBasket} from "./compareBasket";

/**
 * compareBasket : fonction callable (tâche 32). Elle appelle runCompareBasket et transforme
 * ses erreurs en HttpsError, avec la raison précise dans details.reason (docs/api-spec.md).
 * Les 60 secondes laissent de la marge : l'application affiche une erreur après 30 secondes.
 */
export const compareBasket = onCall(
  {timeoutSeconds: 60, memory: "512MiB"},
  async (request) => {
    try {
      return await runCompareBasket(adminDb(), request.auth?.uid, request.data as CompareInput);
    } catch (err) {
      if (err instanceof CompareError) {
        throw new HttpsError(err.code, err.message, {reason: err.reason});
      }
      logger.error("compareBasket : erreur inattendue", err);
      throw new HttpsError("internal", "Comparison failed", {reason: "INTERNAL"});
    }
  },
);
