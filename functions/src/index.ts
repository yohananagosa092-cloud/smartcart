import {setGlobalOptions} from "firebase-functions";
import {onSchedule} from "firebase-functions/scheduler";
import * as logger from "firebase-functions/logger";
import {getApps, initializeApp} from "firebase-admin/app";
import {getFirestore} from "firebase-admin/firestore";
import {ingestRamiLevy} from "./ingest/ingestRamiLevy";

// Même région que ta base Firestore
setGlobalOptions({maxInstances: 10, region: "europe-west1"});

// Tâche 16 : collecte quotidienne des prix de Rami Levy (06:00, heure de Jérusalem)
export const ingestRamiLevyDaily = onSchedule(
  {
    schedule: "every day 06:00",
    timeZone: "Asia/Jerusalem",
    timeoutSeconds: 540,
    memory: "1GiB",
  },
  async () => {
    if (getApps().length === 0) initializeApp();
    const result = await ingestRamiLevy(getFirestore());
    logger.info("Rami Levy : collecte terminée", result);
  }
);
