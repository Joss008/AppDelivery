import { getApps, initializeApp, type FirebaseApp } from 'firebase/app';
import {
  getMessaging,
  getToken,
  isSupported,
  onMessage,
  type MessagePayload,
  type Messaging,
} from 'firebase/messaging';

const firebaseConfig = {
  apiKey: import.meta.env.VITE_FIREBASE_API_KEY as string | undefined,
  authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN as string | undefined,
  projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID as string | undefined,
  storageBucket: import.meta.env.VITE_FIREBASE_STORAGE_BUCKET as string | undefined,
  messagingSenderId: import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID as string | undefined,
  appId: import.meta.env.VITE_FIREBASE_APP_ID as string | undefined,
};

const VAPID_KEY = import.meta.env.VITE_FIREBASE_VAPID_KEY as string | undefined;

export function isFirebaseConfigured(): boolean {
  return Boolean(
    firebaseConfig.apiKey &&
      firebaseConfig.projectId &&
      firebaseConfig.messagingSenderId &&
      firebaseConfig.appId &&
      VAPID_KEY
  );
}

function getFirebaseApp(): FirebaseApp | null {
  if (!isFirebaseConfigured()) {
    return null;
  }
  const existing = getApps();
  if (existing.length > 0) {
    return existing[0];
  }
  return initializeApp(firebaseConfig);
}

export async function getFirebaseMessagingInstance(): Promise<Messaging | null> {
  if (!isFirebaseConfigured()) {
    return null;
  }
  const supported = await isSupported().catch(() => false);
  if (!supported) {
    return null;
  }
  const app = getFirebaseApp();
  return app ? getMessaging(app) : null;
}

function buildFirebaseSwUrl(): string {
  const params = new URLSearchParams();
  if (firebaseConfig.apiKey) params.set('apiKey', firebaseConfig.apiKey);
  if (firebaseConfig.authDomain) params.set('authDomain', firebaseConfig.authDomain);
  if (firebaseConfig.projectId) params.set('projectId', firebaseConfig.projectId);
  if (firebaseConfig.storageBucket) params.set('storageBucket', firebaseConfig.storageBucket);
  if (firebaseConfig.messagingSenderId) {
    params.set('messagingSenderId', firebaseConfig.messagingSenderId);
  }
  if (firebaseConfig.appId) params.set('appId', firebaseConfig.appId);
  return `/firebase-messaging-sw.js?${params.toString()}`;
}

export async function requestFcmToken(): Promise<string | null> {
  const messaging = await getFirebaseMessagingInstance();
  if (!messaging || !VAPID_KEY) {
    return null;
  }

  let registration: ServiceWorkerRegistration | undefined;
  if ('serviceWorker' in navigator) {
    // Scope aislado para no sobrescribir el Service Worker offline (/sw.js) en '/'
    registration = await navigator.serviceWorker.register(buildFirebaseSwUrl(), {
      scope: '/firebase-cloud-messaging-push-scope',
    });
  }

  const token = await getToken(messaging, {
    vapidKey: VAPID_KEY,
    serviceWorkerRegistration: registration,
  });

  return token || null;
}

export async function subscribeForegroundMessages(
  callback: (payload: MessagePayload) => void
): Promise<() => void> {
  const messaging = await getFirebaseMessagingInstance();
  if (!messaging) {
    return () => {};
  }
  return onMessage(messaging, callback);
}
