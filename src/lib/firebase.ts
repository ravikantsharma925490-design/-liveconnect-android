import { initializeApp, getApps, getApp } from 'firebase/app';
import {
  getAuth,
  GoogleAuthProvider,
  initializeAuth,
  inMemoryPersistence,
  type Auth
} from 'firebase/auth';
import { initializeFirestore } from 'firebase/firestore';
import firebaseConfig from '../../firebase-applet-config.json';

const app = getApps().length ? getApp() : initializeApp(firebaseConfig);

export const firebaseAuth = getAuth(app);
export const googleProvider = new GoogleAuthProvider();
googleProvider.setCustomParameters({ prompt: 'select_account' });

export const firestoreDb = initializeFirestore(
  app,
  { experimentalForceLongPolling: true },
  firebaseConfig.firestoreDatabaseId
);

export const FIREBASE_DB_ID = firebaseConfig.firestoreDatabaseId;

const STEPUP_APP_NAME = 'liveconnect-stepup-isolated';
let isolatedStepUpAuth: Auth | null = null;

/**
 * Returns a secondary Firebase Auth instance configured with in-memory
 * persistence so Google popup re-authentication during Step-Up verification
 * never overwrites or disrupts the active main session.
 */
export function getIsolatedStepUpAuth(): Auth {
  if (isolatedStepUpAuth) return isolatedStepUpAuth;
  const existing = getApps().find((a) => a.name === STEPUP_APP_NAME);
  const stepUpApp = existing || initializeApp(firebaseConfig, STEPUP_APP_NAME);
  try {
    isolatedStepUpAuth = initializeAuth(stepUpApp, {
      persistence: inMemoryPersistence
    });
  } catch {
    isolatedStepUpAuth = getAuth(stepUpApp);
  }
  return isolatedStepUpAuth;
}

