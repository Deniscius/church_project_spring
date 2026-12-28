export const STATES = {
  OK: { label: 'Fonctionne', badge: 'success' },
  ATTENTION: { label: 'À surveiller', badge: 'warning' },
  PANNE: { label: 'En panne', badge: 'danger' },
  INACTIF: { label: 'Non configuré', badge: '' },
};

export const SERVICES = {
  DATABASE: 'Base de données',
  DATA_PROTECTION: 'Protection des données',
  PAYMENTS: 'Paiement en ligne (SasPay)',
  MAIL: 'E-mails',
  STORAGE: 'Fichiers',
  MEMORY: 'Mémoire du serveur',
};

const TASKS = {
  'DemandeUnpaidExpiryJob.scheduledReminders': 'Rappels des demandes impayées',
  'DemandeUnpaidExpiryJob.scheduledSweep': 'Annulation des demandes impayées',
  'DemandeCelebrationLifecycleJob.scheduledReminders': 'Rappels avant la célébration',
  'DemandeCelebrationLifecycleJob.scheduledAutoComplete': 'Confirmation des célébrations',
  'SubscriptionExpiryJob.scheduledSweep': 'Fin des abonnements',
  'SasPayPaymentService.poll': 'Vérification des paiements SasPay',
  'MailOutboxWorker.deliver': 'Envoi des e-mails',
  'MailOutboxWorker.maintain': 'Nettoyage des e-mails',
  'InscriptionOtpService.purgeExpired': 'Nettoyage des codes d’inscription',
  'ParishChangeStreams.publish': 'Mise à jour des écrans en direct',
};
export const taskLabel = (code) => TASKS[code] || code;

export const SOURCES = { SERVEUR: 'Serveur', TACHE: 'Tâche automatique', NAVIGATEUR: 'Navigateur' };

export const INTERRUPTIONS = {
  ARRET: 'Serveur arrêté',
  BASE: 'Base de données injoignable',
  REDEMARRAGE: 'Serveur redémarré',
};

export function dateTime(value) {
  return value ? new Date(value).toLocaleString('fr-FR', {
    day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit', second: '2-digit',
  }) : '—';
}

export function duration(from, until) {
  const seconds = Math.max(0, Math.round((new Date(until) - new Date(from)) / 1000));
  if (seconds < 60) return `${seconds} s`;
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  return hours < 48 ? `${hours} h ${minutes % 60} min` : `${Math.floor(hours / 24)} jours`;
}

/** Texte à transmettre à un développeur : tout ce qu’il faut, sans donnée personnelle. */
export function incidentReport(incident) {
  return [
    `Incident Missanye : ${incident.title}`,
    `Origine : ${SOURCES[incident.source] || incident.source} — ${incident.location} (${incident.component})`,
    `Erreur : ${[incident.errorType, incident.message].filter(Boolean).join(' : ') || 'non précisée'}`,
    `Répétitions : ${incident.occurrences} — première ${incident.firstSeen}, dernière ${incident.lastSeen}`,
    `Version : ${incident.version || 'inconnue'}`,
    incident.requestIds?.length ? `Dernière référence : ${incident.requestIds[0]}` : null,
    incident.stack ? `\n${incident.stack}` : null,
  ].filter(Boolean).join('\n');
}
