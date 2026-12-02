import { Capacitor } from "@capacitor/core";
import { PushNotifications } from "@capacitor/push-notifications";

/**
 * FCM (Android seulement) : messages data-only {type:"sync"} envoyés par le
 * Worker quand l'autre téléphone a modifié quelque chose. Activé uniquement si
 * le build embarque google-services.json (VITE_FCM_ENABLED=1, posé par la CI) :
 * sans Firebase initialisé, l'enregistrement planterait côté natif.
 */
export const PUSH_AVAILABLE = Capacitor.getPlatform() === "android" && import.meta.env.VITE_FCM_ENABLED === "1";

/**
 * Enregistre l'appareil auprès de FCM ; `onToken` reçoit chaque jeton (nouveau ou
 * renouvelé), `onSync` chaque message reçu app ouverte. Renvoie de quoi se désabonner.
 */
export function startPush(onToken: (token: string) => void, onSync: () => void): () => void {
  if (!PUSH_AVAILABLE) return () => {};
  const handles = [
    PushNotifications.addListener("registration", ({ value }) => onToken(value)),
    PushNotifications.addListener("pushNotificationReceived", (notification) => {
      if ((notification.data as { type?: string } | undefined)?.type === "sync") onSync();
    }),
    PushNotifications.addListener("registrationError", () => {
      // pas de push : la synchro se fera au retour au premier plan
    }),
  ];
  // Messages data-only : aucune notification affichée, donc pas besoin de la
  // permission POST_NOTIFICATIONS pour obtenir un jeton.
  PushNotifications.register().catch(() => {});
  return () => {
    handles.forEach((h) => void h.then((handle) => handle.remove()));
  };
}
