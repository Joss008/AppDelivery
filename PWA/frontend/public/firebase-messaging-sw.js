importScripts('https://www.gstatic.com/firebasejs/11.0.2/firebase-app-compat.js');
importScripts('https://www.gstatic.com/firebasejs/11.0.2/firebase-messaging-compat.js');

const swUrl = new URL(self.location.href);
const params = swUrl.searchParams;

const firebaseConfig = {
  apiKey: params.get('apiKey') || '',
  authDomain: params.get('authDomain') || '',
  projectId: params.get('projectId') || '',
  storageBucket: params.get('storageBucket') || '',
  messagingSenderId: params.get('messagingSenderId') || '',
  appId: params.get('appId') || '',
};

if (
  firebaseConfig.apiKey &&
  firebaseConfig.projectId &&
  firebaseConfig.messagingSenderId &&
  firebaseConfig.appId
) {
  firebase.initializeApp(firebaseConfig);
  const messaging = firebase.messaging();

  messaging.onBackgroundMessage((payload) => {
    const title = payload.notification?.title || 'Nuevo pedido';
    const options = {
      body: payload.notification?.body || 'Tienes una actualización de pedido.',
      icon: '/icons/icon-192.svg',
      badge: '/icons/icon-192.svg',
      data: payload.data || {},
    };
    self.registration.showNotification(title, options);
  });
}

function resolveSafeInternalUrl(rawUrl) {
  if (typeof rawUrl !== 'string' || !rawUrl.trim()) {
    return '/solicitudes';
  }
  try {
    const parsed = new URL(rawUrl, self.location.origin);
    if (parsed.origin !== self.location.origin) {
      return '/solicitudes';
    }
    return parsed.pathname + parsed.search + parsed.hash;
  } catch {
    return '/solicitudes';
  }
}

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const safePath = resolveSafeInternalUrl(event.notification?.data?.url);

  event.waitUntil(
    clients
      .matchAll({ type: 'window', includeUncontrolled: true })
      .then((windowClients) => {
        for (const client of windowClients) {
          if ('focus' in client && client.url.startsWith(self.location.origin)) {
            client.navigate(safePath);
            return client.focus();
          }
        }
        return clients.openWindow(safePath);
      })
  );
});
