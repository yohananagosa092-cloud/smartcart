/**
 * Collecte Hatzi Hinam depuis cet ordinateur et l'écrit dans Firestore.
 *
 * Pourquoi : le site de Hatzi Hinam (Cloudflare) refuse les serveurs Google Cloud (403),
 * donc ingestPrices échoue pour cette enseigne. Depuis un PC, le site répond normalement.
 * Le script réutilise exactement le code de la collecte (ingestChain), donc mêmes garde-fous
 * et même journal (ingestionRuns).
 *
 * Utilisation (après « firebase login ») :
 *   cd functions && npm run build
 *   node scripts/ingestHatziHinamLocal.js            # projet dev (par défaut)
 *   node scripts/ingestHatziHinamLocal.js <projectId>
 */
const path = require("path");
const os = require("os");
const fs = require("fs");
const {initializeApp, applicationDefault} = require("firebase-admin/app");

const projectId = process.argv[2] || "smartcart-3410a";

/** Identifiants de la session « firebase login » : aucune clé de service à créer. */
function firebaseCliCredential() {
  const file = path.join(os.homedir(), ".config", "configstore", "firebase-tools.json");
  const store = JSON.parse(fs.readFileSync(file, "utf8"));
  const refreshToken = store.tokens && store.tokens.refresh_token;
  if (!refreshToken) throw new Error("Aucune session Firebase : lancez « firebase login » d'abord.");
  // firebase-tools est installé globalement (npm install -g firebase-tools).
  const globalRoot = require("child_process").execSync("npm root -g", {encoding: "utf8", shell: true}).trim();
  const api = require(path.join(globalRoot, "firebase-tools", "lib", "api"));
  // Firestore n'accepte que les identifiants « par défaut » : on écrit un fichier temporaire, supprimé à la fin.
  const tmp = path.join(os.tmpdir(), `smartcart-adc-${process.pid}.json`);
  fs.writeFileSync(tmp, JSON.stringify({
    type: "authorized_user",
    client_id: api.clientId(),
    client_secret: api.clientSecret(),
    refresh_token: refreshToken,
  }), {mode: 0o600});
  process.env.GOOGLE_APPLICATION_CREDENTIALS = tmp;
  process.on("exit", () => fs.rmSync(tmp, {force: true}));
  return applicationDefault();
}

(async () => {
  let credential;
  try {
    credential = process.env.GOOGLE_APPLICATION_CREDENTIALS ? applicationDefault() : firebaseCliCredential();
  } catch (err) {
    console.error("Identifiants introuvables :", err.message);
    process.exit(1);
  }
  initializeApp({credential, projectId});
  const {getFirestore} = require("firebase-admin/firestore");
  const {HATZI_HINAM} = require("../lib/ingest/chains");
  const {ingestChain} = require("../lib/ingest/ingestChain");

  console.log(`Collecte de Hatzi Hinam vers ${projectId}...`);
  // Le site est parfois lent ou coupe la connexion : on réessaie le téléchargement jusqu'à 5 fois.
  const withRetries = async () => {
    for (let attempt = 1; ; attempt++) {
      try {
        return await HATZI_HINAM.download();
      } catch (err) {
        if (attempt >= 5) throw err;
        console.log(`Téléchargement échoué (${err.message}), nouvelle tentative ${attempt + 1}/5...`);
        await new Promise((resolve) => setTimeout(resolve, 5000));
      }
    }
  };
  const result = await ingestChain(getFirestore(), HATZI_HINAM, withRetries);
  console.log("Terminé :", JSON.stringify(result));
})().catch((err) => {
  console.error("ÉCHEC :", err.message);
  process.exit(1);
});
