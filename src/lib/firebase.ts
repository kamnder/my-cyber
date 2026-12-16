import { getApp, getApps, initializeApp } from "firebase/app";
import { getAuth } from "firebase/auth";
import { getFirestore, initializeFirestore, persistentLocalCache, persistentMultipleTabManager } from "firebase/firestore";
import type { Firestore } from "firebase/firestore";
import { getStorage } from "firebase/storage";

const firebaseConfig = {
  apiKey: "AIzaSyDHBNhZwJI9MjYgJYA0yav0vVODFfVXYuM",
  authDomain: "my-cyber-614bf.firebaseapp.com",
  projectId: "my-cyber-614bf",
  storageBucket: "my-cyber-614bf.firebasestorage.app",
  messagingSenderId: "360174504488",
  appId: "1:360174504488:web:c1a27d04e979c93bdec31d",
  measurementId: "G-Q87BDYK94R"
};

export function getFirebaseServices() {
  const app = getApps().length ? getApp() : initializeApp(firebaseConfig);
  let db: Firestore;
  try {
    db = initializeFirestore(app, {
      localCache: persistentLocalCache({ tabManager: persistentMultipleTabManager() })
    });
  } catch (error) {
    // Firestore may already be initialized (e.g. during hot reload).
    db = getFirestore(app);
  }
  return { app, auth: getAuth(app), db, storage: getStorage(app) };
}
