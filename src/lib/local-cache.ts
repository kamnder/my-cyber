const DB_NAME = "my-cyber-local";
const DB_VERSION = 1;
const SNAPSHOTS = "snapshots";
const QUEUE = "pending-operations";

export type PendingOperation = {
  id: string;
  shopId: string;
  kind: string;
  payload: Record<string, unknown>;
  createdAt: number;
};

function openDatabase(): Promise<IDBDatabase> {
  if (typeof indexedDB === "undefined") return Promise.reject(new Error("Local database is unavailable in this browser."));
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      const database = request.result;
      if (!database.objectStoreNames.contains(SNAPSHOTS)) database.createObjectStore(SNAPSHOTS, { keyPath: "key" });
      if (!database.objectStoreNames.contains(QUEUE)) database.createObjectStore(QUEUE, { keyPath: "id" });
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error ?? new Error("Could not open local database."));
  });
}

export async function readCachedSnapshot<T>(key: string, maxAgeMs = 15_000): Promise<T | null> {
  const database = await openDatabase();
  return new Promise((resolve, reject) => {
    const request = database.transaction(SNAPSHOTS, "readonly").objectStore(SNAPSHOTS).get(key);
    request.onsuccess = () => {
      const saved = request.result;
      resolve(saved && Date.now() - Number(saved.savedAt ?? 0) <= maxAgeMs ? saved.value as T : null);
    };
    request.onerror = () => reject(request.error);
    request.addEventListener("loadend", () => database.close());
  });
}

export async function writeCachedSnapshot<T>(key: string, value: T): Promise<void> {
  const database = await openDatabase();
  return new Promise((resolve, reject) => {
    const transaction = database.transaction(SNAPSHOTS, "readwrite");
    transaction.objectStore(SNAPSHOTS).put({ key, value, savedAt: Date.now() });
    transaction.oncomplete = () => { database.close(); resolve(); };
    transaction.onerror = () => { database.close(); reject(transaction.error); };
    transaction.onabort = () => { database.close(); reject(transaction.error); };
  });
}

export async function queueOfflineOperation(operation: PendingOperation): Promise<void> {
  const database = await openDatabase();
  return new Promise((resolve, reject) => {
    const transaction = database.transaction(QUEUE, "readwrite");
    transaction.objectStore(QUEUE).put(operation);
    transaction.oncomplete = () => { database.close(); resolve(); };
    transaction.onerror = () => { database.close(); reject(transaction.error); };
    transaction.onabort = () => { database.close(); reject(transaction.error); };
  });
}

export async function readPendingOperations(shopId: string): Promise<PendingOperation[]> {
  const database = await openDatabase();
  return new Promise((resolve, reject) => {
    const request = database.transaction(QUEUE, "readonly").objectStore(QUEUE).getAll();
    request.onsuccess = () => {
      const rows = (request.result as PendingOperation[]).filter(row => row.shopId === shopId);
      resolve(rows.sort((a, b) => a.createdAt - b.createdAt));
    };
    request.onerror = () => reject(request.error);
    request.addEventListener("loadend", () => database.close());
  });
}

export async function removePendingOperation(id: string): Promise<void> {
  const database = await openDatabase();
  return new Promise((resolve, reject) => {
    const transaction = database.transaction(QUEUE, "readwrite");
    transaction.objectStore(QUEUE).delete(id);
    transaction.oncomplete = () => { database.close(); resolve(); };
    transaction.onerror = () => { database.close(); reject(transaction.error); };
    transaction.onabort = () => { database.close(); reject(transaction.error); };
  });
}
