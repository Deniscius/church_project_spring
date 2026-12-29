import React, { useEffect, useSyncExternalStore } from 'react';
import { getApiBaseUrl } from '../../config/apiBaseUrl';
import { isSlow, onSlowChange } from '../../services/http/slowService';

/** Réveille le serveur dès l'ouverture du site, et explique l'attente si elle dure. */
export default function SlowServiceNotice() {
  const slow = useSyncExternalStore(onSlowChange, isSlow);

  useEffect(() => {
    fetch(`${getApiBaseUrl()}/actuator/health/liveness`, { mode: 'no-cors', credentials: 'omit' }).catch(() => {});
  }, []);

  return (
    <div role="status">
      {slow ? <p className="slow-service">Le service se met en route. Gardez cette page ouverte, cela peut prendre quelques minutes.</p> : null}
    </div>
  );
}
