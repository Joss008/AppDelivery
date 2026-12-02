import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { extractApiError, pwaFcmApi } from '../api';
import {
  isFirebaseConfigured,
  requestFcmToken,
  subscribeForegroundMessages,
} from '../firebase';
import { useAuth } from './AuthContext';

const FCM_TOKEN_STORAGE_KEY = 'pwa_delivery_fcm_token';

export interface PushNotificationItem {
  id: string;
  title: string;
  body: string;
  url?: string;
}

interface NotificationContextValue {
  isConfigured: boolean;
  isSupported: boolean;
  permission: NotificationPermission | 'unsupported';
  fcmToken: string | null;
  isRegistering: boolean;
  error: string | null;
  latestNotification: PushNotificationItem | null;
  enableNotifications: () => Promise<boolean>;
  disableNotifications: () => Promise<void>;
  dismissNotification: () => void;
}

const NotificationContext = createContext<NotificationContextValue | null>(null);

export function NotificationProvider({ children }: { children: ReactNode }) {
  const { isAuthenticated, mustChangePassword } = useAuth();
  const queryClient = useQueryClient();

  const isConfigured = isFirebaseConfigured();
  const isSupported =
    typeof window !== 'undefined' &&
    'Notification' in window &&
    'serviceWorker' in navigator;

  const [permission, setPermission] = useState<
    NotificationPermission | 'unsupported'
  >(() => (isSupported ? Notification.permission : 'unsupported'));
  const [fcmToken, setFcmToken] = useState<string | null>(() =>
    localStorage.getItem(FCM_TOKEN_STORAGE_KEY)
  );
  const [isRegistering, setIsRegistering] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [latestNotification, setLatestNotification] =
    useState<PushNotificationItem | null>(null);

  const syncTokenWithBackend = useCallback(async () => {
    if (!isSupported || !isConfigured || !isAuthenticated || mustChangePassword) {
      return false;
    }

    setIsRegistering(true);
    setError(null);
    try {
      const token = await requestFcmToken();
      if (!token) {
        return false;
      }
      const dispositivo = navigator.userAgent.slice(0, 150);
      await pwaFcmApi.registrarToken(token, dispositivo);
      localStorage.setItem(FCM_TOKEN_STORAGE_KEY, token);
      setFcmToken(token);
      return true;
    } catch (err) {
      setError(extractApiError(err).message);
      return false;
    } finally {
      setIsRegistering(false);
    }
  }, [isAuthenticated, isConfigured, isSupported, mustChangePassword]);

  const enableNotifications = useCallback(async () => {
    if (!isSupported) {
      setError('Tu navegador no soporta notificaciones push.');
      return false;
    }
    if (!isConfigured) {
      setError('Firebase no está configurado en el entorno (.env).');
      return false;
    }

    const result = await Notification.requestPermission();
    setPermission(result);
    if (result !== 'granted') {
      setError('Permiso de notificaciones denegado por el usuario.');
      return false;
    }

    return syncTokenWithBackend();
  }, [isConfigured, isSupported, syncTokenWithBackend]);

  const disableNotifications = useCallback(async () => {
    const stored = localStorage.getItem(FCM_TOKEN_STORAGE_KEY);
    try {
      if (isAuthenticated && stored) {
        await pwaFcmApi.eliminarToken(stored);
      }
    } catch {
      // No bloquear cierre de sesión o desactivación local
    } finally {
      localStorage.removeItem(FCM_TOKEN_STORAGE_KEY);
      setFcmToken(null);
    }
  }, [isAuthenticated]);

  const dismissNotification = useCallback(() => {
    setLatestNotification(null);
  }, []);

  useEffect(() => {
    if (!isAuthenticated || mustChangePassword || !isSupported || !isConfigured) {
      return;
    }
    if (Notification.permission !== 'granted') {
      return;
    }

    let cancelled = false;
    void requestFcmToken()
      .then(async (token) => {
        if (cancelled || !token) return;
        const dispositivo = navigator.userAgent.slice(0, 150);
        await pwaFcmApi.registrarToken(token, dispositivo);
        if (!cancelled) {
          localStorage.setItem(FCM_TOKEN_STORAGE_KEY, token);
          setFcmToken(token);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(extractApiError(err).message);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [isAuthenticated, isConfigured, isSupported, mustChangePassword]);

  useEffect(() => {
    if (!isAuthenticated || mustChangePassword || !isSupported || !isConfigured) {
      return;
    }

    let unsubscribe: (() => void) | undefined;
    let active = true;

    void subscribeForegroundMessages((payload) => {
      if (!active) return;
      const title = payload.notification?.title || 'Nuevo pedido';
      const body =
        payload.notification?.body || 'Tienes una nueva actualización de pedido.';
      const url = payload.data?.url || '/solicitudes';

      setLatestNotification({
        id: `${Date.now()}`,
        title,
        body,
        url,
      });

      void queryClient.invalidateQueries({ queryKey: ['pwa-pedidos'] });
    }).then((unsub) => {
      if (active) {
        unsubscribe = unsub;
      } else {
        unsub();
      }
    });

    return () => {
      active = false;
      if (unsubscribe) {
        unsubscribe();
      }
    };
  }, [isAuthenticated, isConfigured, isSupported, mustChangePassword, queryClient]);

  const value = useMemo<NotificationContextValue>(
    () => ({
      isConfigured,
      isSupported,
      permission,
      fcmToken,
      isRegistering,
      error,
      latestNotification,
      enableNotifications,
      disableNotifications,
      dismissNotification,
    }),
    [
      isConfigured,
      isSupported,
      permission,
      fcmToken,
      isRegistering,
      error,
      latestNotification,
      enableNotifications,
      disableNotifications,
      dismissNotification,
    ]
  );

  return (
    <NotificationContext.Provider value={value}>
      {children}
    </NotificationContext.Provider>
  );
}

export function useNotifications(): NotificationContextValue {
  const context = useContext(NotificationContext);
  if (!context) {
    throw new Error(
      'useNotifications debe utilizarse dentro de NotificationProvider'
    );
  }
  return context;
}
