import {setGlobalOptions} from "firebase-functions";

// Même région que ta base Firestore
setGlobalOptions({maxInstances: 10, region: "europe-west1"});
