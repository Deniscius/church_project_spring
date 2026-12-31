#!/usr/bin/env node
/**
 * Contrôle UX mesurable du site Missanye, avec une API entièrement simulée.
 *
 *   node ux_check.mjs [--base http://127.0.0.1:5173] [--out /tmp/ux-check] [--only demande,paiement]
 *
 * Aucune requête ne sort vers un vrai backend : refuse toute adresse non locale.
 * Il mesure ce qui est mesurable. Il ne remplace pas la lecture des captures.
 */
import { createRequire } from 'node:module';
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { PERMISSIONS } from '../src/constants/roles.js';

const require = createRequire(import.meta.url);
let chromium;
try {
  ({ chromium } = require('playwright'));
} catch {
  console.error('Playwright est requis (npm i -g playwright && npx playwright install chromium).');
  process.exit(2);
}

const arg = (name, fallback) => {
  const i = process.argv.indexOf(`--${name}`);
  return i > -1 ? process.argv[i + 1] : fallback;
};
const BASE = arg('base', 'http://127.0.0.1:5173').replace(/\/$/, '');
const OUT = arg('out', '/tmp/ux-check');
const ONLY = arg('only', '').split(',').filter(Boolean);
if (!['localhost', '127.0.0.1'].includes(new URL(BASE).hostname)) {
  console.error('Adresse locale uniquement (localhost / 127.0.0.1).');
  process.exit(2);
}
mkdirSync(OUT, { recursive: true });

/* ── Données simulées ── */
const DAYS = ['DIMANCHE', 'LUNDI', 'MARDI', 'MERCREDI', 'JEUDI', 'VENDREDI', 'SAMEDI'];
const CODE = 'MS-SP-ABCDEFGHJK';
const parish = { publicId: 'p1', id: 'p1', nom: 'Paroisse Saint-Pierre', isActive: true, adresse: 'Lomé', doyenneNom: 'Lomé Centre', liturgyFollowUp: true };
// Écrans « …-ferme » : paroisse où le suivi des équipes n’est pas ouvert ; « vie-… » : paroisse où tout l’est.
const parishOf = (name) => (/-ferme(-|$)/.test(name) ? { ...parish, liturgyFollowUp: false } : name.startsWith('vie-') ? { ...parish, parishLife: true, catechism: true } : parish);
const horaires = DAYS.flatMap((jourSemaine, i) => ['06:00:00', '18:30:00'].map((heureCelebration, j) => ({
  publicId: `h${i}${j}`, jourSemaine, heureCelebration, libelle: j ? 'Messe du soir' : 'Messe du matin',
  isActive: true, natureHonoraire: i ? 'NORMALE' : 'DOMINICALE', paroissePublicId: 'p1', paroisseNom: parish.nom, statusDel: false,
})));
const type = { publicId: 't1', libelle: 'Messe d’action de grâce', typeDemandeEnum: 'EUCHARISTIE', isActive: true, delaiMinimumHeures: 24, joursCelebrationAutorises: DAYS, paroissePublicId: 'p1', statusDel: false };
const forfait = (id, nature, montant, n) => ({ publicId: id, nomForfait: `Forfait ${id}`, natureForfait: nature, montantForfait: montant, nombreJour: n, nombreCelebration: n, joursCelebrationAutorises: DAYS, heurePersonnalise: false, isActive: true, typeDemandePublicId: 't1', statusDel: false });
const demande = {
  publicId: 'd1', codeSuivie: CODE, intention: 'Action de grâce pour la famille', nomFidele: 'Akossiwa', prenomFidele: 'Afi',
  paroisseNom: parish.nom, paroissePublicId: 'p1', typeDemandeLibelle: type.libelle, statutDemande: 'EN_ATTENTE', statutValidation: 'VALIDEE',
  statutPaiement: 'NON_PAYE', modePaiement: 'TMONEY', typePaiementLibelle: 'TMoney', typePaiementPublicId: 'tm', montant: 2000,
  dateDebut: '2030-01-06', datesCelebration: ['2030-01-06'], dates: [], celebrationSlots: [{ date: '2030-01-06', heure: '18:30:00', celebre: false }], validationRequise: false, paiementDisponible: true, createdAt: '2029-12-20T10:00:00',
};
const PERMS = ['dashboard:view', 'demand:read', 'demand:edit', 'demand:validate', 'payment:read', 'payment:manage', 'invoice:read', 'treasury:read', 'treasury:manage', 'payout:manage', 'schedule:read', 'schedule:manage', 'liturgy:manage', 'liturgy:validate', 'request-type:read', 'pricing:read', 'pastoral:read', 'collection:read', 'collection:write', 'choir:read', 'profile:read', 'receipt:manage', 'user:manage', 'request-type:manage', 'pricing:manage', 'choir:manage', 'choir:invite', 'pastoral:manage', 'pastoral:publish', 'pastoral:contacts', 'parish-history:read', 'agenda:read', 'program:validate', 'catechism:manage', 'catechism:teach', 'catechism:admit'];
const user = { id: 'u1', username: 'secretaire', nom: 'Test', prenom: 'Secrétaire', role: 'ADMIN', isGlobal: false, permissions: PERMS };
// Droits réels du secrétariat et de la comptabilité, pour les écrans « …-secretaire » et « …-comptable ».
const NOT_CLERK = ['schedule:manage', 'liturgy:validate', 'treasury:manage', 'payout:manage', 'demand:validate', 'user:manage', 'payment:delete', 'program:validate', 'catechism:admit'];
const NOT_ACCOUNTANT = ['schedule:manage', 'liturgy:manage', 'liturgy:validate', 'payment:manage', 'demand:edit', 'demand:validate', 'user:manage', 'payment:delete', 'pastoral:manage', 'program:validate', 'catechism:manage', 'catechism:teach', 'catechism:admit'];
const personas = {
  secretaire: { ...user, id: 'u2', username: 'akouvi.lawson', prenom: 'Akouvi', nom: 'Lawson', role: 'SECRETAIRE', permissions: PERMS.filter((item) => !NOT_CLERK.includes(item)) },
  comptable: { ...user, id: 'u4', username: 'yao.mensah', prenom: 'Yao', nom: 'Mensah', role: 'COMPTABLE_LOCAL', permissions: PERMS.filter((item) => !NOT_ACCOUNTANT.includes(item)) },
  administrateur: { ...user, permissions: [...PERMS.filter((item) => !['demand:edit', 'demand:validate', 'liturgy:validate', 'payment:manage', 'treasury:manage', 'program:validate', 'catechism:admit'].includes(item)), 'demand:delete', 'payment:delete'] },
  cure: { ...user, id: 'u6', username: 'pere.agbeko', prenom: 'Emmanuel', nom: 'Agbeko', role: 'CURE', permissions: PERMS.filter((item) => !['demand:edit', 'payment:manage', 'user:manage'].includes(item)) },
  catechiste: { ...user, id: 'u7', username: 'ama.tossou', prenom: 'Ama', nom: 'Tossou', role: 'CATECHISTE', permissions: ['profile:read', 'agenda:read', 'catechism:teach'] },
};
personas.stagiaire = { ...personas.secretaire, id: 'u5', prenom: 'Esi', nom: 'Amegan', stageFin: new Date(Date.now() + 2 * 864e5).toISOString().slice(0, 10) };
const personaOf = (name) => personas[name.split('-').pop()];
// Écrans « plateforme-… » : compte global, sans paroisse ouverte.
const platformUser = { ...user, username: 'admin', prenom: 'Équipe', nom: 'Missanye', role: 'SUPER_ADMIN', isGlobal: true, permissions: Object.values(PERMISSIONS) };

/* Équipes et clergé : noms fictifs ; dimanches proches de la date du jour, sauf la messe e1. */
const shift = (iso, days) => new Date(Date.parse(iso) + days * 864e5).toISOString().slice(0, 10);
const now = new Date().toISOString().slice(0, 10);
const nextSunday = shift(now, 7 - new Date(now).getUTCDay());
const lastSunday = shift(nextSunday, -7);
const ROLE_NEEDS = { CELEBRANT: ['Célébrant principal', 'ALWAYS'], FIRST_READING: ['Première lecture', 'SUNDAY'], PSALM: ['Psaume', 'SUNDAY'], SECOND_READING: ['Deuxième lecture', 'SUNDAY'], CHOIR: ['Chorale', 'SUNDAY'], SERVERS: ['Servants d’autel', 'SUNDAY'], FIDEI_CUSTOS: ['Fidei custos', 'SUNDAY'] };
const participant = (id, name, kind, serviceCodes, more) => ({ id, name, kind, active: true, serviceCodes, memberIds: [], recentServices: 1, version: 0, ...more });
const mass = (id, date, hour, answers, more) => {
  const assignments = Object.entries(answers).map(([roleCode, [participantId]]) => ({ roleCode, participantId }));
  return {
    id, title: 'Messe dominicale', kind: 'MASS', startsAt: `${date}T${hour}:00`, endsAt: `${date}T${hour.replace(/^../, (h) => String(Number(h) + 1).padStart(2, '0'))}:00`,
    place: 'Paroisse Saint-Pierre', status: 'DRAFT', version: 1, sourceHoraireId: `h-${id}`, sourceState: 'SYNCED', special: false, psalmSung: true, attendanceAt: null, assignments,
    follow: Object.entries(answers).map(([roleCode, [participantId, answer]]) => ({ roleCode, participantId, answer, answeredAt: answer === 'PENDING' ? null : '2030-01-02T10:00:00', answeredBy: answer === 'PENDING' ? null : 'Akouvi Lawson', served: null, replaces: null })),
    ...more,
  };
};
const YES = 'CONFIRMED';
const team = { CELEBRANT: ['i1', YES], FIRST_READING: ['i2', YES], SECOND_READING: ['i3', YES], CHOIR: ['i4', YES], SERVERS: ['i6', YES], FIDEI_CUSTOS: ['i7', YES] };
const liturgy = {
  roles: Object.entries(ROLE_NEEDS).map(([code, [label, need]]) => ({ code, label, need })),
  participants: [
    participant('i1', 'Père Jean Amouzou', 'PRIEST', ['CELEBRANT']), participant('i8', 'Père Kossi Mensah', 'PRIEST', ['CELEBRANT']),
    participant('i2', 'Afi Lawson', 'PERSON', ['FIRST_READING', 'SECOND_READING']), participant('i3', 'Paul Koffi', 'PERSON', ['FIRST_READING', 'SECOND_READING'], { recentServices: 3 }),
    participant('i9', 'Akou Senam', 'PERSON', ['FIRST_READING', 'SECOND_READING', 'PSALM'], { recentServices: 0 }),
    participant('i4', 'Chœur Magnificat', 'GROUP', ['CHOIR']), participant('i5', 'Chorale Sainte-Marie', 'GROUP', ['CHOIR'], { recentServices: 2 }),
    participant('i6', 'Équipe des servants', 'GROUP', ['SERVERS'], { recentServices: 8 }), participant('i7', 'Koffi Adjo', 'PERSON', ['FIDEI_CUSTOS']),
  ],
  events: [
    mass('e1', '2030-01-06', '07:00', { ...team, CHOIR: ['i4', 'UNAVAILABLE'] }),
    { ...mass('e2', '2030-01-04', '18:00', {}), title: 'Adoration', kind: 'ADORATION', status: 'PUBLISHED', sourceHoraireId: null, sourceState: 'MANUAL' },
    mass('e3', nextSunday, '07:00', { ...team, CHOIR: ['i4', 'UNAVAILABLE'] }),
    mass('e4', nextSunday, '09:00', { CELEBRANT: ['i8', YES], FIRST_READING: ['i9', 'PENDING'], CHOIR: ['i5', YES], SERVERS: ['i6', YES], FIDEI_CUSTOS: ['i7', YES] }),
    mass('e5', lastSunday, '00:00', team, { status: 'PUBLISHED' }),
  ],
  absences: [{ id: 'a1', participantId: 'i9', startsAt: '2030-01-08T00:00:00', endsAt: '2030-01-10T00:00:00' }],
};
const priest = (id, name, duty, startedOn, more) => ({ id, name, duty, startedOn, endedOn: null, version: 0, participantId: null, userId: null, accountEndsOn: null, absentUntil: null, nextMasses: [], massesToReassign: 0, ...more });
const clergy = {
  visible: true,
  members: [
    priest('c1', 'Père Kossi Mensah', 'CURE', '2023-09-01', { participantId: 'i8', userId: 'u1', nextMasses: [`${nextSunday}T09:00:00`] }),
    priest('c2', 'Père Jean Amouzou', 'VICAIRE', '2025-10-01', { participantId: 'i1', userId: 'u7', absentUntil: shift(now, 8), massesToReassign: 2 }),
    priest('c3', 'Emmanuel Kpodar', 'DIACRE', '2026-07-01'),
    priest('c4', 'Père Paul Adjavon', 'CURE', '2016-09-01', { endedOn: '2023-08-31' }),
  ],
  suggestions: [{ name: 'Père Luc Agbodjan', duty: 'VICAIRE', userId: 'u8' }],
};

const members = [
  { publicId: 'u1', username: 'secretaire', prenom: 'Secrétaire', nom: 'Test', role: 'ADMIN', isActive: true, telephone: '90112233', email: 'secretaire@paroisse.test' },
  { publicId: 'u2', username: 'akouvi.lawson', prenom: 'Akouvi', nom: 'Lawson', role: 'SECRETAIRE', isActive: true, email: 'akouvi@paroisse.test' },
  { publicId: 'u7', username: 'jean.koffi', prenom: 'Jean', nom: 'Koffi', role: 'VICAIRE', isActive: true },
  { publicId: 'u5', username: 'esi.amegan', prenom: 'Esi', nom: 'Amegan', role: 'SECRETAIRE', isActive: true, stageFin: '2031-03-31' },
  { publicId: 'u6', username: 'kodjo.adjei', prenom: 'Kodjo', nom: 'Adjei', role: 'SECRETAIRE', isActive: true, stageFin: '2026-08-31' },
];
const closing = (publicId, statut, values) => ({ publicId, statut, secretaireId: 'u5', secretaire: 'Esi Amegan', cloturePar: 'Esi Amegan', clotureLe: '2030-01-04T17:05:00', premier: '2030-01-03T08:10:00', dernier: '2030-01-04T16:40:00', nombre: 9, attendu: 21000, compte: 21000, ecart: 0, ...values });
const caisses = (me) => ({
  ouvertes: [
    { secretaireId: 'u2', nom: 'Akouvi Lawson', nombre: 12, attendu: 27500, premier: '2030-01-04T08:00:00', dernier: '2030-01-05T10:12:00', aMoi: me?.id === 'u2', partie: false, aCloturer: me?.id === 'u2' },
    { secretaireId: 'u6', nom: 'Kodjo Adjei', nombre: 2, attendu: 4000, premier: '2029-12-28T08:00:00', dernier: '2029-12-28T11:00:00', aMoi: false, partie: true, aCloturer: true },
  ],
  aRecevoir: [closing('g1', 'REMISE'), closing('g2', 'REMISE', { secretaire: 'Akouvi Lawson', cloturePar: 'Akouvi Lawson', nombre: 15, attendu: 34000, compte: 33500, ecart: -500, motifEcart: 'Une pièce de 500 manque' })],
  historique: [closing('g3', 'RECUE', { traitePar: 'Yao Mensah', traiteLe: '2030-01-03T09:00:00' })], totalHistorique: 1, page: 0, size: 20,
});
const card = (id, values) => ({ id, version: 1, values });
const pastoral = {
  years: [card('y1', { name: '2029-2030', startsOn: '2020-09-01', endsOn: '2040-08-31', zone: 'Africa/Lome' })],
  people: [card('i1', { name: 'Père Jean Amouzou', kind: 'PRIEST', phone: '90 11 22 33' }), card('i2', { name: 'Afi Lawson', kind: 'PERSON' })],
  structures: [card('s1', { name: 'Conseil pastoral paroissial', kind: 'CPP', active: true }), card('s3', { name: 'Conseil paroissial pour les affaires économiques', kind: 'CPAE', active: true }), card('s2', { name: 'Commission liturgie', kind: 'COMMISSION', active: true }), card('s4', { name: 'Commission mass média', kind: 'COMMISSION', active: true }), card('s5', { name: 'Chorale Sainte-Cécile', kind: 'CHOIR', active: true }), card('s6', { name: 'Légion de Marie', kind: 'MOVEMENT', active: true }), card('s7', { name: 'Femmes catholiques', kind: 'ASSOCIATION', active: true })],
  mandates: [card('m1', { participantId: 'i2', structureId: 's1', responsibility: 'Présidente', startsOn: '2024-01-01', endsOn: null }), card('m2', { participantId: 'i1', structureId: 's1', responsibility: 'Membre', startsOn: '2024-01-01', endsOn: null }), card('m3', { participantId: 'i2', structureId: 's4', responsibility: 'Secrétaire', startsOn: '2024-01-01', endsOn: null })],
  activities: [card('a1', { title: 'Réunion du conseil pastoral', yearId: 'y1', structureId: 's1', startsOn: '2030-01-05', time: '18:00:00', durationMinutes: 60, frequency: 'ONCE', place: 'Salle paroissiale', state: 'DRAFT' }), card('a2', { title: 'Pèlerinage', yearId: 'y1', startsOn: null, durationMinutes: 480, frequency: 'ONCE', place: 'Togoville', state: 'DRAFT' })],
  occurrences: [{ activityId: 'a1', title: 'Réunion du conseil pastoral', date: '2030-01-05', startsAt: '2030-01-05T18:00:00', endsAt: '2030-01-05T19:00:00', place: 'Salle paroissiale', state: 'DRAFT', timing: 'Heure fixe' }],
  choirs: [], celebrations: [], contactsVisible: true,
};

const annuaire = [
  ['p1', 'Paroisse Saint-Pierre', 'ACTIVE'], ['p2', 'Paroisse Sainte-Rita', 'EN_ATTENTE_PAIEMENT'], ['p3', 'Paroisse Christ-Roi de Kpalimé et de ses environs', 'SUSPENDUE'], ['p4', 'Paroisse Saint-Joseph', 'PROSPECT'],
].map(([id, nom, statutTenant]) => ({ ...parish, publicId: id, id, nom, statutTenant, isActive: statutTenant === 'ACTIVE', doyennePublicId: 'y1', email: `${id}@paroisse.test`, telephone: '+22890112233' }));
const abonnement = (id, values) => ({ publicId: `s${id}`, paroissePublicId: id, paroisseNom: annuaire.find((row) => row.publicId === id).nom, paroisseActive: true, plan: 'ANNUEL', montant: 100000, statut: 'ACTIF', ...values });
const dossier = { publicId: 'i1', nomParoisse: 'Paroisse Saint-Michel', adresse: 'Adidogomé, Lomé', doyenneNom: 'Lomé Ouest', email: 'saint-michel@paroisse.test', telephone: '+22890445566', adminPrenom: 'Kossi', adminNom: 'Mensah', adminEmail: 'kossi@paroisse.test', adminTelephone: '+22891223344', adminUsername: 'kossi.mensah', planAbonnement: 'ANNUEL', montantAbonnement: 100000, statut: 'SOUMISE', mandatCurePresent: true, adminCniPresent: true, createdAt: '2030-01-03T09:00:00', membres: [{ prenom: 'Ama', nom: 'Doe', username: 'ama.doe', roleParoisse: 'SECRETAIRE', email: 'ama@paroisse.test' }] };
const formules = [['MENSUEL', 'Mensuel', 10000, 1], ['ANNUEL', 'Annuel', 100000, 12]].map(([code, nom, montantXof, dureeMois], i) => ({ publicId: `l${i}`, code, nom, montantXof, dureeMois, actif: true, featured: i === 1, ordreAffichage: i * 10 }));
const gain = (nombre) => ({ nombre, montant: nombre * 150 });

/** Réponses propres à la plateforme. undefined : la réponse commune convient. */
function platformMock(path) {
  if (path.includes('/auth/me')) return { user: platformUser, paroisses: [], selectedParoisse: null };
  if (path.includes('/monitoring/incidents')) return [{ id: 'n1', source: 'SERVEUR', severity: 'ERREUR', title: 'Enregistrement impossible', location: 'POST /demandes', component: 'DemandeService', errorType: 'IllegalStateException', message: 'Valeur absente', occurrences: 3, firstSeen: '2030-01-04T08:00:00', lastSeen: '2030-01-05T08:00:00', requestIds: ['0b3a7a52-7d0f-4f1e-9a51-0d5a6a0c7b11'], stack: 'DemandeService.create(DemandeService.java:120)' }];
  if (path.includes('/monitoring')) return {
    services: [{ code: 'DATABASE', state: 'OK', detail: 'Répond en 4 ms' }, { code: 'MAIL', state: 'ATTENTION', detail: '2 e-mails en attente' }],
    tasks: [{ code: 'MailOutboxWorker.deliver', state: 'OK', lastRun: '2030-01-05T08:00:00', nextRun: '2030-01-05T08:01:00' }],
    interruptions: [{ kind: 'REDEMARRAGE', from: '2030-01-05T03:00:00', until: '2030-01-05T03:01:10' }],
    points: Array.from({ length: 24 }, (_, i) => ({ at: `2030-01-05T${String(i).padStart(2, '0')}:00:00`, requests: 20 + i * 3, serverErrors: i % 9 === 0 ? 1 : 0, averageMs: 40 + i, memoryPercent: 50 + i % 7 })),
    routes: [{ name: 'GET /api/v1/demandes/paroisse/{id}/liste', requests: 1240, averageMs: 62, errors: 0 }, { name: 'POST /api/v1/demandes', requests: 210, averageMs: 95, errors: 2 }],
    totals: { requests: 1450, serverErrors: 2, averageMs: 58, maxMs: 910 }, openIncidents: 1, state: 'ATTENTION', checkedAt: '2030-01-05T08:00:00', startedAt: '2030-01-05T03:01:10', version: 'abcdef1', sampleEverySeconds: 60,
  };
  if (path.includes('/gains')) return { mois: '2030-01', aujourdhui: gain(4), duMois: gain(212), depuisLeDebut: gain(1890), paroisses: annuaire.slice(0, 2).map((row, i) => ({ paroissePublicId: row.publicId, nom: row.nom, ...gain(130 - i * 48) })), jours: ['2030-01-05', '2030-01-04'].map((date, i) => ({ date, ...gain(4 + i) })) };
  if (path.includes('/administrative-audit')) return { content: [{ publicId: 'a1', action: 'DEMAND_VALIDATION_UPDATED', outcome: 'SUCCESS', actorName: 'Akouvi Lawson', actorUsername: 'akouvi.lawson', targetType: 'DEMANDE', occurredAt: '2030-01-05T10:12:00' }, { publicId: 'a2', action: 'DB_UPDATE_PAROISSE', outcome: 'DENIED', actorName: 'Opération SQL', actorUsername: 'SYSTEM', targetType: 'PAROISSE', occurredAt: '2030-01-05T09:00:00' }], totalElements: 60, totalPages: 3, number: 0, size: 25 };
  if (path.includes('/plans-saas')) return formules;
  if (path.includes('/abonnements')) return [abonnement('p1', { finAt: '2030-12-01T00:00:00', joursRestants: 320, activatedAt: '2029-12-01T10:00:00', activationSource: 'MANUEL', activatedByNom: 'Équipe Missanye' }), abonnement('p2', { statut: 'EN_ATTENTE', paroisseActive: false }), abonnement('p3', { statut: 'EXPIRE', paroisseActive: false, finAt: '2030-01-01T00:00:00', joursRestants: -12 })];
  if (path.includes('/paiements-a-verifier')) return [{ id: 'x1', subscription: false, paroisse: parish.nom, codeSuivie: 'MS-SP-AB12CD34EF', nom: 'Afi Akossiwa', telephone: '+22890112233', montantAttendu: 2150, montantRecu: 2000, referenceSaspay: '7d1f0c52-3b8e-4a57-9c11-0f5b2f7f6a10', date: '2030-01-05T10:00:00' }];
  if (path.includes('/reversements')) return [['EN_ATTENTE', 50000], ['PAYE', 125000]].map(([statut, montant], i) => ({ publicId: `v${i}`, paroissePublicId: 'p1', paroisseNom: parish.nom, montant, statut, titulaireCompte: 'Paroisse Saint-Pierre', nomBanque: 'Orabank Togo', ibanOrRib: 'TG53TG0090604310346500400070', createdAt: '2030-01-05T10:00:00', traiteAt: i ? '2030-01-06T10:00:00' : null, referenceVirement: i ? 'VIR-2030-11' : null }));
  if (path.includes('/inscriptions-paroisse')) return [dossier, { ...dossier, publicId: 'i2', nomParoisse: 'Paroisse Sainte-Rita', statut: 'APPROUVEE', paroissePublicId: 'p2', paroisseActive: false }];
  if (path.includes('/doyennes')) return [{ publicId: 'y1', nom: 'Lomé Centre', rang: 1, description: 'Centre-ville et bord de mer' }, { publicId: 'y2', nom: 'Lomé Ouest', rang: 2 }];
  if (path.includes('/affectations')) return [passage('s1', parish.nom, 'SECRETAIRE', '2029-09-01T08:00:00'), passage('s2', 'Paroisse Sainte-Rita', 'SECRETAIRE', '2027-02-01T08:00:00', '2029-08-31T18:00:00')];
  if (path.includes('/admin/users/u2')) return members[1];
  if (path.includes('/admin/users')) return [{ ...members[0], isGlobal: true, role: 'SUPER_ADMIN' }, members[1], { publicId: 'u3', prenom: 'Yao', nom: 'Agbeko', role: 'CURE', isActive: false }];
  if (path.includes('/paroisse-access')) return [{ publicId: 'x1', userPublicId: 'u2', userPrenom: 'Akouvi', userNom: 'Lawson', userRole: 'SECRETAIRE', userActive: true, userEmail: 'akouvi@paroisse.test', paroissePublicId: 'p1', paroisseNom: parish.nom, doyenneNom: parish.doyenneNom, active: true }];
  if (path.includes('catalogue-modele')) return { ...parish, publicId: 'pm', isSystem: true };
  if (/\/paroisses\/p\d$/.test(path)) return annuaire.find((row) => path.endsWith(row.publicId));
  if (/\/paroisses(\?|$)/.test(path)) return annuaire;
  return undefined;
}

const quetes = [
  ['FIRST', 'Quête d’offertoire', 'OTHER_DAYS'], ['IMPEREE', 'Quête impérée', 'FIRST_SUNDAY'],
  ...['lundi', 'mardi', 'mercredi', 'jeudi', 'vendredi', 'samedi', 'dimanche'].map((jour, i) => [`NATIVE_${i + 1}`, `Natifs du ${jour}`, 'FIRST_SUNDAY']),
  ['THANKS', 'Quête de remerciement', 'FIRST_SUNDAY'], ['C_1', 'Construction de l’église', 'ON_DEMAND'], ['C_2', 'Dîme', 'ON_DEMAND', false],
].map(([code, label, moment, active = true]) => ({ code, label, moment, active }));
const passage = (publicId, paroisseNom, roleParoisse, du, au = null) => ({ publicId, prenom: 'Yao', nom: 'Agbeko', paroissePublicId: 'p1', paroisseNom, roleParoisse, du, au });

/* Groupes, programmes, agenda et bilan : noms fictifs. */
const monday = shift(now, -((new Date(now).getUTCDay() + 6) % 7));
const yearNow = now.slice(0, 4);
const lifeYear = { id: 'y27', name: yearNow, startsOn: `${yearNow}-01-01`, endsOn: `${yearNow}-12-31`, dueOn: `${yearNow}-01-15`, version: 1 };
const lifeGroups = [
  ['g1', 'Légion de Marie', 'MOVEMENT', 'Kodjo Agbeko', 'SUBMITTED', 14, 6, 1], ['g2', 'Renouveau Sainte-Trinité', 'PRAYER_GROUP', 'Afi Lawson', 'OPEN', 0, 0, 0],
  ['g3', 'Association des femmes', 'ASSOCIATION', null, 'OPEN', 3, 3, 0], ['g4', 'Chorale Sainte-Cécile', 'CHOIR', 'Yao Mensah', 'VALIDATED', 22, 0, 0], ['g5', 'Conseil pastoral paroissial', 'CPP', 'Ama Koffi', 'VALIDATED', 12, 0, 0],
].map(([id, name, kind, leader, status, activities, waiting, toCheck]) => ({ id, groupId: id, name, kind, leader, phone: leader ? '+22890000000' : null, members: 0, active: true, version: 1, status, activities, waiting, toCheck, returned: 0, submittedAt: `${yearNow}-01-09T10:00:00Z`, submittedBy: leader, validatedAt: `${yearNow}-01-10T10:00:00Z`, linkGiven: false }));
const line = (id, title, frequency, more = {}) => ({ id, version: 1, title, frequency, startsOn: `${yearNow}-01-01`, endsOn: `${yearNow}-12-31`, weekday: null, time: '18:00:00', durationMinutes: 60, place: 'Chapelle', state: 'DRAFT', note: null, conflict: null, ...more });
const lifeLines = [
  line('l1', 'Récollection', 'ONCE', { startsOn: `${yearNow}-02-13`, endsOn: null, time: '09:00:00', place: 'Salle paroissiale', conflict: { with: 'Conseil pastoral paroissial', date: `${yearNow}-02-13`, time: '09:00:00', others: 0, freePlace: 'Chapelle' } }),
  line('l2', 'Réunion hebdomadaire', 'WEEKLY', { weekday: 'TUESDAY', time: '17:30:00' }), line('l3', 'Visite aux malades', 'FIRST_WEEKDAY', { weekday: 'SATURDAY', time: '15:00:00', place: 'Hôpital' }),
  ...[4, 5, 6, 7, 8, 9].map((n) => line(`l${n}`, `Pèlerinage ${n}`, 'ONCE', { startsOn: `${yearNow}-05-2${n}`, endsOn: null, time: '06:00:00', place: 'Togoville' })),
  line('l10', 'Retraite annuelle', 'ONCE', { startsOn: null, endsOn: null, time: null, place: 'À préciser' }),
  line('l11', 'Veillée', 'ONCE', { startsOn: `${yearNow}-05-15`, endsOn: null, place: 'Église', note: 'Choisissez une heure après la messe du soir.' }),
  line('l12', 'Prière du groupe', 'WEEKLY', { weekday: 'THURSDAY', state: 'CONFIRMED' }),
];
const agendaItem = (source, id, date, time, title, group, place, more = {}) => ({ source, id, date, time, endTime: null, title, group, groupId: source === 'ACTIVITY' && group ? 'g1' : null, place, day: 1, days: 1, recurring: true, outcome: null, movedTo: null, movedTime: null, movedFrom: null, ...more });
const lifePlaces = ['Chapelle', 'Église', 'Salle paroissiale'];
const fileLines = [
  { title: 'Récollection de carême', frequency: 'ONCE', startsOn: `${yearNow}-02-13`, endsOn: null, weekday: null, time: '08:30:00', durationMinutes: 210, place: 'Salle paroissiale', source: 'Samedi 13 février · Récollection de carême · 8h30 - 12h · Salle paroissiale', warning: null },
  { title: 'Pèlerinage', frequency: 'ONCE', startsOn: null, endsOn: null, weekday: null, time: null, durationMinutes: null, place: 'Togoville', source: 'Pèlerinage · Togoville', warning: 'La date n’a pas été trouvée.' },
];
function lifeMock(path) {
  if (path.endsWith('/groupes')) return lifeGroups;
  if (path.includes('/fichier')) return fileLines;
  if (path.includes('/lien')) return { token: 'lien-de-demonstration', expiresOn: lifeYear.endsOn };
  if (/\/programmes\/[^/?]+/.test(path)) return { ...lifeGroups[0], year: lifeYear, validatedBy: null, lines: lifeLines, places: lifePlaces };
  if (path.includes('/programmes')) return { year: lifeYear, years: [lifeYear], programs: [{ ...lifeGroups[4], groupId: null, name: 'Toute la paroisse', kind: null, leader: null, status: 'OPEN', activities: 4 }, ...lifeGroups] };
  if (path.includes('/agenda')) return {
    groups: lifeGroups.map(({ id, name }) => ({ id, name })),
    items: [
      agendaItem('MASS', 'm1', shift(monday, 1), '06:00:00', 'Messe du matin', null, 'Église'), agendaItem('ACTIVITY', 'l2', shift(monday, 1), '17:30:00', 'Réunion hebdomadaire', 'Légion de Marie', 'Chapelle'),
      agendaItem('CATECHISM', 'k1', shift(monday, 2), '16:00:00', 'Catéchèse : première année', 'Catéchèse', 'Salle paroissiale'),
      agendaItem('ACTIVITY', 'l12', shift(monday, 3), '18:00:00', 'Prière du groupe', 'Renouveau Sainte-Trinité', 'Chapelle', { outcome: 'CANCELLED' }), agendaItem('ACTIVITY', 'l13', shift(monday, 3), '19:00:00', 'Répétition', 'Chorale Sainte-Cécile', 'Salle paroissiale', { outcome: 'MOVED', movedTo: shift(monday, 4) }),
      agendaItem('ACTIVITY', 'l13', shift(monday, 4), '19:00:00', 'Répétition', 'Chorale Sainte-Cécile', 'Salle paroissiale', { movedFrom: shift(monday, 3) }),
      agendaItem('MASS', 'm2', shift(monday, 6), '07:00:00', 'Messe dominicale', 'Chorale Sainte-Cécile', 'Église'), agendaItem('ACTIVITY', 'l14', shift(monday, 6), null, 'Retraite', null, 'Ailleurs', { day: 2, days: 3, recurring: false }),
    ],
  };
  if (path.includes('/bilan')) return { groups: lifeGroups.map((group, i) => ({ ...group, planned: 16 - i, held: 14 - i, moved: i % 2, cancelled: 1, toConfirm: i ? 0 : 1 })), toConfirm: [{ activityId: 'l1', date: shift(now, -12), title: 'Récollection', group: 'Légion de Marie' }] };
  return [];
}

/* Catéchèse : noms fictifs. */
const ktYear = Number(yearNow) - (now.slice(5, 7) < '09' ? 1 : 0);
const ktTeachers = [['t1', 'Ama Tossou', true, ['1re année, groupe A']], ['t2', 'Komlan Adzo', false, ['3e année', 'Confirmation']], ['t3', 'Sélom Gaba', false, []], ['t4', 'Efua Dogbé', false, [], false]]
  .map(([id, name, account, groups, active = true]) => ({ id, name, phone: '+22890000000', account, active, groups, version: 1 }));
const ktGroups = [
  ['k1', 'COMMUNION', 1, '1re année, groupe A', '09:00:00', 'Salle 1', 't1', 24], ['k2', 'COMMUNION', 1, '1re année, groupe B', '09:00:00', 'Salle 2', null, 22], ['k3', 'COMMUNION', 3, '3e année', '10:30:00', 'Salle 1', 't2', 25],
  ['k4', 'CONFIRMATION', 1, 'Confirmation', '10:30:00', 'Salle 2', 't2', 18], ['k5', 'ADULT', 1, 'Catéchumènes adultes', null, null, null, 0],
].map(([id, path, step, name, time, place, teacher, people]) => ({ id, path, step, name, weekday: time ? 'SATURDAY' : null, time, durationMinutes: 60, place, teachers: ktTeachers.filter((item) => item.id === teacher).map((item) => ({ id: item.id, name: item.name })), people, lastRollCall: people ? shift(now, -5) : null, version: 1 }));
const ktNames = [['Abotsi', 'Akossiwa'], ['Amegan', 'Kodjo Emmanuel'], ['Dogbé', 'Grâce'], ['Gbeassor', 'Paul'], ['Lawson', 'Josué'], ['Sossou', 'Rita'], ['Tetteh', 'Yao'], ['Wilson', 'Marthe'], ['Zinsou', 'Esther'], ['Ziga', 'Kossi']];
const ktPeople = ktNames.map(([lastName, firstNames], i) => ({ id: `e${i}`, lastName, firstNames, groupId: 'k3', group: '3e année', sessions: 12, absences: i === 4 ? 5 : i % 3, absentInRow: i === 4 ? 3 : 0, incomplete: i === 3 }));
const ktStep = (year, step, more = {}) => ({ year, groupId: `k${step}`, path: 'COMMUNION', step, group: step === 1 ? '1re année' : `${step}e année`, result: 'PASSED', sessions: 28, absences: 2, teachers: ['Efua Dogbé'], ...more });
function catechismMock(path, method) {
  if (path.includes('/mes-groupes')) return ktGroups.slice(0, 1);
  if (path.includes('/appel/')) return { groupId: 'k1', group: '1re année, groupe A', date: now, taken: false, takenBy: null, dates: [shift(now, -7), shift(now, -14)], people: ktPeople.map((person) => ({ ...person, present: true })) };
  if (path.includes('/annee-suivante')) return { from: ktYear, to: ktYear + 1, moved: 0, groups: [{ ...ktGroups[2], next: 'Confirmation', people: ktPeople.slice(0, 6) }, { ...ktGroups[3], next: null, people: ktPeople.slice(6) }] };
  if (path.includes('/sacrements/')) return { year: ktYear, kind: 'COMMUNION', people: ktPeople.map((person, i) => ({ ...person, state: i === 3 || i === 4 ? 'CHECK' : 'READY', toCheck: i === 3 ? ['Baptême à vérifier'] : i === 4 ? ['5 absences sur 12 rencontres'] : [], receivedOn: null })).concat(path.includes('BAPTISM') ? [{ ...ktPeople[0], id: 'e20', state: 'ADMITTED', toCheck: [], receivedOn: null }] : []) };
  if (path.includes('/catechistes')) return ktTeachers;
  if (/\/groupes\/k/.test(path)) return { group: ktGroups[2], year: ktYear, people: ktPeople };
  if (/\/personnes\/e/.test(path)) return { ...ktPeople[1], birthDate: '2015-03-14', baptism: 'YES', baptisedOn: '2015-04-12', baptisedAt: 'Paroisse Sainte-Rita', guardianName: 'Adjo Amegan', guardianPhone: '+22890000000', guardianConsent: false, leftOn: null, leftReason: null, version: 1, steps: [ktStep(ktYear, 3, { result: null, sessions: 12, absences: 1, teachers: ['Komlan Adzo'] }), ktStep(ktYear - 1, 2), ktStep(ktYear - 2, 1)], sacraments: [], removable: true };
  if (path.includes('/personnes')) return method === 'POST' ? { id: null, same: ktPeople.slice(0, 1) } : ktPeople;
  return { year: ktYear, years: [ktYear, ktYear - 1], startsOn: `${ktYear}-10-03`, endsOn: `${ktYear + 1}-06-27`, settings: { communionYears: 3, confirmationYears: 1, adultYears: 1 }, groups: ktGroups, people: 89, places: ['Salle 1', 'Salle 2'], nextReady: false };
}

function mock(path, authed, platform, persona, parish, method) {
  if (path.includes('/catechese')) return catechismMock(path, method);
  if (path.includes('/programmes-groupes')) return path.includes('/fichier') ? fileLines : { parish: parish.nom, name: 'Renouveau Sainte-Trinité', leader: 'Afi Lawson', year: lifeYear, status: 'OPEN', submittedAt: null, lines: lifeLines.slice(1), places: lifePlaces };
  if (path.includes('/paroisses/p1/vie/')) return lifeMock(path);
  const own = platform ? platformMock(path) : undefined;
  if (own !== undefined) return own;
  if (path.includes('/auth/me')) return authed ? { user: persona || user, paroisses: [parish], selectedParoisse: parish } : null;
  if (path.includes('/plans-saas/public')) return formules;
  if (path.includes('/paroisses/annuaire/')) return [{ publicId: 'n1', nom: 'Paroisse Saint-Michel', adresse: 'Adidogomé, Lomé' }];
  if (path.includes('/otp/envoyer')) return {};
  if (path.includes('/otp/verifier')) return { otpProof: 'preuve', adminUsername: 'kossi.mensah', email: 'kossi@paroisse.test' };
  if (path.includes('/doyennes')) return [{ publicId: 'y1', nom: 'Lomé Centre', rang: 1 }, { publicId: 'y2', nom: 'Lomé Ouest', rang: 2 }];
  if (path.endsWith('/inscriptions-paroisse')) return { nomParoisse: 'Paroisse Saint-Michel' };
  if (path.includes('/horaires/public')) return [{ paroissePublicId: 'p1', publicId: 'p1', paroisseNom: parish.nom, nom: parish.nom, pageParoisse: parish.liturgyFollowUp, horaires }];
  const day = new Date().toLocaleDateString('en-CA', { timeZone: 'Africa/Lome' });
  if (path.includes('/celebrations/paroisse/')) return ['06:00:00', '18:30:00'].map((heure, i) => ({ heure, libelleMesse: i ? 'Messe du soir' : 'Messe du matin', nombreIntentions: 2, intentions: [1, 2].map((n) => ({ demandeDatePublicId: `c${i}${n}`, demandePublicId: 'd1', intention: demande.intention, demandeurPrenom: 'Afi', demandeurNom: 'Akossiwa', statutPaiement: n > 1 ? 'NON_PAYE' : 'PAYE', celebre: false })) }));
  if (path.includes('/quetes/rapport')) return { rows: [{ month: '2030-01', category: 'Quête d’offertoire', celebrationTime: '06:00:00', place: 'Église', total: 45000 }], total: 45000, draftCount: 0, submittedCount: 1, currency: 'XOF' };
  if (path.includes('/quetes')) return {
    total: 2, closed: false, page: 0, size: 100, categories: quetes,
    entries: ['DRAFT', 'SUBMITTED'].map((status, i) => ({ id: `q${i + 1}`, operationId: `o${i}`, collectedOn: '2030-01-06', title: 'Quête du dimanche 6 janvier', status, version: 1, declaredTotal: 45000, computedTotal: 45000, complete: true, lines: [{ categoryCode: 'FIRST', amount: 45000, celebrationTime: '06:00:00', place: 'Église' }] })),
  };
  if (path.includes('/administrative-audit/paroisses/')) {
    const content = [
      ['PAYOUT_REQUESTED', '2030-01-06T10:42:00', 'Kodjo Mensah', { montant: 50000 }],
      ['COLLECTION_VALIDATED', '2030-01-06T09:15:00', 'Kodjo Mensah'],
      ['CASH_COLLECTED', '2030-01-06T08:05:00', 'Akouvi Lawson', { montant: 2000 }],
      ['DEMAND_CREATED', '2030-01-05T18:20:00', null, { montant: 2000 }],
      ['DB_UPDATE_FORFAIT_TARIF', '2030-01-05T11:02:00', 'Ama Koffi', { montant: 2500, ancienMontant: 2000 }],
      ['PARISH_BANK_ACCOUNT_CHANGED', '2030-01-05T10:50:00', 'Ama Koffi'],
      ['PARISH_ACCESS_GRANTED', '2030-01-05T10:30:00', 'Ama Koffi', { membre: 'Kodjo Mensah' }],
    ].map(([action, date, auteur, more], i) => ({ publicId: `l${i}`, action, date, auteur, element: `e${i}`, ...more }));
    return { content, totalElements: content.length };
  }
  if (path.includes('/comptabilite/comptes/')) return { soldeDisponible: 184500, soldeEnAttente: 50000 };
  if (path.includes('/reversements/paroisse/')) return [{ publicId: 'v1', montant: 50000, statut: 'EN_ATTENTE', createdAt: '2030-01-05T10:00:00', demandeParNom: 'Kodjo Mensah' }];
  if (path.includes('/caisse/paroisse/') && !path.includes('/details-paiement/')) return caisses(persona);
  if (path.includes('/caisse')) return { total: 12000, totalDuJour: 2000, totalDuMois: 12000, nombre: 1, encaissements: { page: 0, size: 20, totalElements: 1, content: [{ publicId: 'k1', fidele: 'Afi Akossiwa', montant: 2000, dateEncaissement: '2030-01-05T10:12:00', encaisseurNom: 'Akouvi Lawson', codeSuivie: 'MS-UX-1' }] } };
  if (/\/facture\/(paroisse\/[^/]+\/liste|[^/]+$)/.test(path)) {
    const facture = { publicId: 'f1', refFacture: 'FAC-UX-0001', montant: 2000, statutPaiement: 'PAYE', dateEmission: '2030-01-05T10:00:00', datePaiement: '2030-01-05T10:12:00', prenomFidele: 'Afi', nomFidele: 'Akossiwa', intention: 'Action de grâce', codeSuivieDemande: 'MS-UX-1', demandePublicId: 'd1', reglement: { montantCharge: 2150, montantFraisPlateforme: 150, montantNet: 2000, idTransaction: 'T1', statut: 'PAYE' } };
    return path.includes('/liste') ? { factures: { content: [facture], page: 0, size: 20, totalElements: 1, totalPages: 1 }, revientParoisse: 1850, resteAPayer: 0 } : facture;
  }
  if (path.includes('/liturgie')) return liturgy;
  if (/\/public\/[^/]+\/clerge/.test(path)) return clergy.members.slice(0, 3).map(({ name, duty }) => ({ name, duty }));
  if (path.includes('/clerge')) return clergy;
  if (path.includes('/programme')) return [{ date: path.match(/debut=([\d-]+)/)?.[1] || day, creneaux: horaires.slice(0, 2) }];
  if (path.includes('/programmations/jour/')) return [1, 2].map((n) => ({ demandeDatePublicId: `dd${n}`, demandePublicId: 'd1', codeSuivie: CODE, dateCelebration: day, heureCelebration: '06:00:00', horaireLibelle: 'Messe du matin', intention: demande.intention, fidele: 'Afi Akossiwa', typeDemandeLibelle: type.libelle, statutDemande: 'VALIDEE', statutPaiement: n > 1 ? 'PAYE' : 'NON_PAYE', celebre: false, modifiable: true, disponible: true }));
  if (path.endsWith('/stats')) return { total: 12, enAttente: 2, validees: 10, recentes: [demande], impayeesProchesCelebration: 1, aTraiter: 3, impayeesProches: [{ ...demande, statutDemande: 'VALIDEE' }] };
  if (path.includes('/horaires/h')) return horaires[1];
  if (path.includes('/horaires')) return [...horaires, { ...horaires[0], publicId: 'hx', libelle: 'Solennité de Marie', dateSpecifique: '2031-05-24', jourSemaine: 'SAMEDI', natureHonoraire: 'SPECIALE', uniqueSurParoisse: true }];
  if (path.includes('/anciens')) return [passage('s3', parish.nom, 'GESTIONNAIRE', '2027-02-01T08:00:00', '2029-08-31T18:00:00')];
  if (path.includes('/admin/users/u2')) return members[1];
  if (path.includes('/admin/users')) return members;
  if (path.includes('/admin/profile')) return members[0];
  if (path.includes('/chorales')) return [{ publicId: 'ch1', nom: 'Chorale Sainte-Cécile', description: 'Messe de 9 h', linkedAt: '2026-12-20T10:00:00' }, { publicId: 'ch2', nom: 'Chœur des jeunes' }];
  if (path.includes('/pastoral')) return pastoral;
  if (/\/paroisses\/p1$/.test(path)) return { ...parish, email: 'contact@paroisse.test', telephone: '+22890112233', logoPresent: false, statutTenant: 'ACTIVE' };
  if (/\/paroisses\/public/.test(path)) return [parish, { ...parish, publicId: 'p2', id: 'p2', nom: 'Paroisse Sainte-Rita' }];
  if (path.includes('/type-demandes/t')) return type;
  if (path.includes('/type-demandes')) return [type];
  if (path.includes('/forfait-tarifs')) return [forfait('f1', 'NORMALE', 2000, 1), forfait('f2', 'DOMINICALE', 5000, 1), forfait('f9', 'NORMALE', 18000, 9)];
  if (path.includes('/type-paiement')) return [{ publicId: 'tm', libelle: 'TMoney', mode: 'TMONEY' }, { publicId: 'fl', libelle: 'Flooz', mode: 'FLOOZ' }, { publicId: 'es', libelle: 'Au comptant', mode: 'ESPECES' }];
  const price = (mode, fee) => ({ mode, montantFacture: 2000, montantFraisPlateforme: 150, montantFraisAgregeateur: fee || 0, montantFrais: 150 + (fee || 0), montantCharge: 2150 + (fee || 0), providerFeesPending: !fee });
  if (path.includes('/paiements/quote')) return price('TMONEY', 54);
  if (path.includes('/paiements/frais')) return [price('TMONEY', 54), price('FLOOZ', 43), price('CARTE')];
  if (path.includes('/demandes/payee')) return { ...demande, publicId: 'payee', statutDemande: 'VALIDEE', statutPaiement: 'PAYE', modePaiement: 'ESPECES', typePaiementLibelle: 'Espèces', dateDetailsPaiement: '2029-12-21T09:00:00', enregistreParNom: 'Akouvi Lawson', encaisseurNom: 'Akouvi Lawson' };
  if (/\/demandes\/(code|d1)/.test(path)) return demande;
  if (/\/demandes\/paroisse\/[^/]+\/liste/.test(path)) return { content: [demande, { ...demande, publicId: 'd2', statutDemande: 'VALIDEE' }, { ...demande, publicId: 'd3', statutDemande: 'VALIDEE', statutPaiement: 'PAYE', dateDetailsPaiement: '2029-12-21T09:00:00' }], totalElements: 43, totalPages: 3, page: 0, size: 20 };
  if (/\/demandes(\?|\/paroisse\/[^/]+(\?|$))/.test(path)) return path.includes('page=') ? { content: [demande], totalElements: 1, totalPages: 1, number: 0, size: 20 } : [demande];
  return [];
}

/* ── Écrans : [nom, chemin, connecté ?, préparation] ── */
const today = new Date(Date.now() + 10 * 864e5).toISOString().slice(0, 10);
const filled = { intention: 'Action de grâce pour la famille', telCountryIso: 'TG', telNational: '90123456', telFidele: '+22890123456' };
const chosen = { ...filled, paroissePublicId: 'p1', paroisseNom: parish.nom, typeDemandePublicId: 't1', typeDemandeLibelle: type.libelle, forfaitTarifPublicId: 'f1', forfaitLabel: 'Messe normale', forfaitNature: 'NORMALE', forfaitNombreCelebration: 1, forfaitNombreJour: 1, forfaitMontant: 2000, dateDebut: today, horairePublicId: `h${new Date(`${today}T12:00`).getDay()}1`, horaireLibelle: 'Messe du soir', horaireHeureCelebration: '18:30', forfaitJoursCelebrationAutorises: DAYS, typeDemandeJoursCelebrationAutorises: DAYS, typeDemandeDelaiMinimumHeures: 24, typePaiementPublicId: 'tm', typePaiementMode: 'TMONEY' };
const next = (label) => (page) => page.getByRole('button', { name: label, exact: true }).click();
const register = (stop) => async (page) => {
  const press = (name) => page.getByRole('button', { name, exact: true }).click();
  const choose = async (field, option) => { await page.locator(field).click(); await page.getByRole('option', { name: option }).click(); };
  await choose('#reg-doyenne', 'Lomé Ouest');
  await choose('#reg-paroisse', 'Paroisse Saint-Michel');
  if (stop === 1) return;
  await press('Continuer');
  if (stop === 'erreurs') return press('Recevoir mon code');
  await page.locator('#reg-adminPrenom').fill('Kossi');
  await page.locator('#reg-adminNom').fill('Mensah');
  await page.locator('#reg-admin-email').fill('kossi@paroisse.test');
  await press('Recevoir mon code');
  await page.locator('#reg-code').fill('482913');
  if (stop === 2) return;
  await press('Vérifier le code');
  const file = { name: 'mandat-du-cure.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.4') };
  await page.locator('#reg-mandat').setInputFiles(file);
  if (stop === 3) return;
  await page.locator('#reg-cni').setInputFiles({ ...file, name: 'carte-identite.pdf' });
  await press('Envoyer le dossier');
  await page.getByRole('heading', { name: 'Votre dossier est envoyé' }).waitFor();
};
const fillEnrolment = async (page) => {
  await page.fill('#person-lastName', 'Koumako'); await page.fill('#person-firstNames', 'Grâce Akossiwa');
  await page.getByRole('button', { name: 'Oui', exact: true }).click(); await page.getByRole('button', { name: '1re année, groupe A' }).click();
};
const openMenu = async (page) => { const menu = page.locator('.mobile-tabs').getByRole('button', { name: 'Menu' }); if (await menu.isVisible()) await menu.click(); };
const sendFile = async (page) => { await page.locator('input[type=file]').setInputFiles({ name: 'programme.docx', mimeType: 'application/octet-stream', buffer: Buffer.from('PK') }); await page.getByRole('heading', { name: /trouvées/ }).waitFor(); };
const SCREENS = [
  ['accueil', '/'],
  ['demande-1-intention', '/demande'],
  ['demande-1-erreur', '/demande', false, null, next('Continuer')],
  ['demande-1-paroisse', '/demande', false, chosen, next('Changer de paroisse')],
  ['demande-1-jour', '/demande', false, chosen],
  ['demande-1-calendrier', '/demande', false, chosen, next('Autre jour')],
  ['demande-2-envoi', '/demande?etape=2', false, chosen],
  ['confirmation', '/demande/confirmation'],
  ['horaires', '/horaires'],
  ['suivi', '/suivi'],
  ['suivi-envoye', '/suivi', false, null, async (page) => { await page.locator('#track-phone-national').fill('90112233'); await page.getByRole('button', { name: 'Recevoir mes codes' }).click(); }],
  ['suivi-resultat', '/suivi/resultat'],
  ['paiement', '/paiement'],
  ['paiement-retour', '/paiement?status=pending'],
  ['offres', '/offres'],
  ['demande-2-email', '/demande?etape=2', false, chosen, async (page) => { const field = page.locator('input[type=email]').first(); await field.fill('afi.mensah@gmial.com'); await field.press('Tab'); }],
  ['inscription-paroisse', '/inscription-paroisse'],
  ['inscription-paroisse-choisie', '/inscription-paroisse', false, null, register(1)],
  ['inscription-paroisse-erreurs', '/inscription-paroisse', false, null, register('erreurs')],
  ['inscription-paroisse-code', '/inscription-paroisse', false, null, register(2)],
  ['inscription-paroisse-documents', '/inscription-paroisse', false, null, register(3)],
  ['inscription-paroisse-envoyee', '/inscription-paroisse', false, null, register(4)],
  ['telechargement', '/telechargement'],
  ['plan-du-site', '/plan-du-site'],
  ['connexion', '/admin/login'],
  ['admin-tableau-de-bord', '/admin/dashboard', true],
  ['admin-menu', '/admin/dashboard', true, null, async (page) => { const menu = page.locator('.mobile-tabs button'); if (await menu.isVisible()) await menu.click(); }],
  ['admin-jour', '/admin/programmations/2030-01-06', true],
  ['admin-demandes', '/admin/demandes', true],
  ['admin-demande-nouvelle', '/admin/demandes/nouvelle', true],
  ['admin-demande-detail', '/admin/demandes/d1', true],
  ['admin-demande-jour', '/admin/demandes/d1/modifier', true],
  ['admin-demandes-toutes', '/admin/demandes?vue=toutes', true],
  ['admin-feuille-intentions', '/admin/feuille-intentions', true],
  ['admin-jour-messes', '/admin/programmations/2030-01-06', true, null, next('Modifier les messes de ce jour')],
  ['admin-liturgie-regler', '/admin/liturgie', true],
  ['admin-liturgie', '/admin/liturgie?mois=2030-01', true],
  ['admin-liturgie-messe', '/admin/liturgie/2030-01-06/e1', true],
  ['admin-liturgie-office', '/admin/liturgie/nouvel-office', true],
  ['admin-liturgie-changer', '/admin/liturgie/2030-01-06/e1', true, (page) => page.getByRole('button', { name: /^Changer Afi/ }).click()],
  ['admin-liturgie-presences', `/admin/liturgie/${lastSunday}/e5`, true, (page) => page.locator('.attendance input').nth(1).uncheck()],
  ['admin-liturgie-personnes', '/admin/liturgie?vue=personnes', true],
  ['admin-liturgie-services', '/admin/liturgie?vue=services', true],
  ['admin-menu-ferme', '/admin/pastorale', true],
  ['admin-liturgie-ferme', '/admin/liturgie?mois=2030-01', true],
  ['admin-liturgie-ferme-messe', '/admin/liturgie/2030-01-06/e1', true],
  ['admin-liturgie-ferme-personnes', '/admin/liturgie?vue=personnes', true],
  ['admin-liturgie-ferme-services', '/admin/liturgie?vue=services', true],
  ['admin-clerge-ferme', '/admin/clerge', true],
  ['paroisse-ferme', '/paroisse/p1', false],
  ['admin-clerge', '/admin/clerge', true],
  ['admin-clerge-fiche', '/admin/clerge/c2', true],
  ['admin-clerge-ajouter', '/admin/clerge/ajouter', true],
  ['admin-clerge-nomination', '/admin/clerge/c2/nomination', true, (page) => page.fill('#departure-last', '2031-08-31')],
  ['paroisse', '/paroisse/p1', false],
  ['admin-tresorerie', '/admin/tresorerie', true],
  ['admin-caisse', '/admin/tresorerie?vue=especes', true],
  ['admin-caisse-secretaire', '/admin/tresorerie', true],
  ['admin-caisse-cloture-secretaire', '/admin/tresorerie', true, null, async (page) => { await page.getByRole('button', { name: 'Clôturer ma caisse' }).click(); await page.getByLabel('Argent compté, en F CFA').fill('27000'); }],
  ['admin-caisse-comptable', '/admin/tresorerie?vue=especes', true],
  ['admin-tableau-stagiaire', '/admin/dashboard', true],
  ['admin-demande-payee-administrateur', '/admin/demandes/payee', true],
  ['admin-equipe-stagiaire-ajout', '/admin/equipe/nouveau', true, null, async (page) => { await page.getByLabel(/^Stagiaire/).check(); }],
  ['admin-quetes', '/admin/quetes?mois=2030-01', true],
  ['admin-quete', '/admin/quetes/2030-01/q2', true],
  ['admin-quetes-noms', '/admin/quetes/noms', true],
  ['admin-quete-saisie', '/admin/quetes/2030-01/q1/modifier', true],
  ['admin-historique', '/admin/historique', true],
  ['admin-factures', '/admin/factures', true],
  ['admin-facture', '/admin/factures/f1', true],
  ['admin-paiements', '/admin/paiements', true],
  ['admin-horaires', '/admin/horaires', true],
  ['admin-horaire-nouveau', '/admin/horaires/nouveau', true],
  ['admin-horaire-date', '/admin/horaires/nouveau', true, null, next('À une date précise')],
  ['admin-horaire', '/admin/horaires/h01/modifier', true],
  ['admin-tarifs', '/admin/types-demandes', true],
  ['admin-type-nouveau', '/admin/types-demandes/nouveau', true],
  ['admin-tarif', '/admin/forfaits/f9/modifier', true],
  ['admin-equipe', '/admin/equipe', true],
  ['admin-equipe-ajout', '/admin/equipe/nouveau', true],
  ['admin-equipe-membre', '/admin/equipe/u2/modifier', true],
  ['admin-recu', '/admin/recu', true],
  ['admin-profil', '/admin/profil', true],
  ['admin-chorales', '/admin/chorales', true],
  ['admin-pastorale', '/admin/pastorale', true],
  ['admin-pastorale-ajout', '/admin/pastorale', true, null, next('Ajouter une activité')],
  ['admin-pastorale-personnes', '/admin/pastorale', true, null, next('Personnes')],
  ['admin-pastorale-groupes', '/admin/pastorale', true, null, next('Groupes')],
  ['admin-pastorale-groupe', '/admin/pastorale', true, null, async (page) => { await next('Groupes')(page); await page.getByRole('button', { name: /^Conseil pastoral paroissial/ }).click(); }],
  ['admin-pastorale-membre-ajout', '/admin/pastorale', true, null, async (page) => { await next('Groupes')(page); await page.getByRole('button', { name: /^Conseil pastoral paroissial/ }).click(); await page.getByRole('button', { name: 'Ajouter un membre' }).click(); }],
  ['vie-accueil-cure', '/admin/dashboard', true],
  ['vie-menu-cure', '/admin/groupes', true, null, openMenu],
  ['vie-menu-secretaire', '/admin/tresorerie', true, null, openMenu],
  ['vie-menu-comptable', '/admin/tresorerie', true, null, openMenu],
  ['vie-menu-administrateur', '/admin/recu', true, null, openMenu],
  ['vie-agenda', '/admin/agenda', true],
  ['vie-agenda-comptable', '/admin/agenda', true],
  ['vie-agenda-activite', '/admin/agenda', true, null, (page) => page.getByRole('button', { name: /Réunion hebdomadaire/ }).click()],
  ['vie-agenda-reporter', '/admin/agenda', true, null, async (page) => { await page.getByRole('button', { name: /Réunion hebdomadaire/ }).click(); await next('Reporter')(page); await page.fill('#move-date', shift(now, 9)); }],
  ['vie-agenda-ajout', '/admin/agenda', true, null, async (page) => { await next('Ajouter une activité')(page); await next('Chaque semaine')(page); }],
  ['vie-programmes', '/admin/groupes', true],
  ['vie-programmes-secretaire', '/admin/groupes', true],
  ['vie-programmes-comptable', '/admin/groupes', true],
  ['vie-rappel', '/admin/groupes', true, null, next('Rappeler Renouveau Sainte-Trinité')],
  ['vie-annee', '/admin/groupes', true, null, next('Changer les dates')],
  ['vie-groupes', '/admin/groupes?vue=groupes', true],
  ['vie-groupe-ajout', '/admin/groupes?vue=groupes', true, null, next('Ajouter un groupe')],
  ['vie-membres', '/admin/pastorale', true],
  ['vie-bilan', '/admin/groupes?vue=bilan', true],
  ['vie-programme', '/admin/groupes/programme/g1', true],
  ['vie-programme-secretaire', '/admin/groupes/programme/g1', true],
  ['vie-programme-renvoi', '/admin/groupes/programme/g1', true, null, next('Renvoyer avec un mot')],
  ['vie-programme-ligne', '/admin/groupes/programme/g1', true, null, (page) => page.getByRole('button', { name: 'Changer Visite aux malades' }).click()],
  ['vie-programme-fichier', '/admin/groupes/programme/g1', true, null, async (page) => { await next('Lire un fichier Word ou Excel')(page); await sendFile(page); }],
  ['vie-catechese', '/admin/catechese', true],
  ['vie-catechese-actions', '/admin/catechese', true, null, (page) => page.getByText('Autres actions').click()],
  ['vie-catechese-groupe-ajout', '/admin/catechese', true, null, async (page) => { await page.getByText('Autres actions').click(); await next('Ajouter un groupe')(page); }],
  ['vie-catechese-durees', '/admin/catechese', true, null, async (page) => { await page.getByText('Autres actions').click(); await next('Changer les durées et les dates')(page); }],
  ['vie-catechese-inscrits', '/admin/catechese?vue=inscrits', true],
  ['vie-catechese-inscrire', '/admin/catechese/inscrire', true, null, fillEnrolment],
  ['vie-catechese-meme-nom', '/admin/catechese/inscrire', true, null, async (page) => { await fillEnrolment(page); await next('Inscrire Grâce')(page); }],
  ['vie-catechese-groupe', '/admin/catechese/groupe/k3', true],
  ['vie-catechese-fiche', '/admin/catechese/personne/e1', true],
  ['vie-catechese-fiche-modifier', '/admin/catechese/personne/e1', true, null, next('Modifier la fiche')],
  ['vie-catechese-fiche-groupe', '/admin/catechese/personne/e1', true, null, next('Changer de groupe')],
  ['vie-catechese-catechistes', '/admin/catechese?vue=catechistes', true],
  ['vie-catechese-catechiste-fiche', '/admin/catechese?vue=catechistes', true, null, (page) => page.getByRole('button', { name: /Sélom Gaba/ }).click()],
  ['vie-catechese-sacrements-cure', '/admin/catechese?vue=sacrements', true],
  ['vie-catechese-sacrements-secretaire', '/admin/catechese?vue=sacrements', true],
  ['vie-catechese-admettre-cure', '/admin/catechese?vue=sacrements', true, null, next('Admettre les 8 prêts')],
  ['vie-catechese-admis-cure', '/admin/catechese?vue=sacrements', true, null, next('Baptême')],
  ['vie-catechese-annee', '/admin/catechese/annee-suivante', true],
  ['vie-appel-catechiste', '/admin/dashboard', true],
  ['vie-appel-absent-catechiste', '/admin/appel', true, null, (page) => page.getByRole('checkbox', { name: /Lawson/ }).click()],
  ['vie-mon-groupe-catechiste', '/admin/mon-groupe', true],
  ['vie-responsable', '/programme#lien-de-demonstration', false],
  ['vie-responsable-ajout', '/programme#lien-de-demonstration', false, null, next('Ajouter une activité')],
  ['vie-responsable-fichier', '/programme#lien-de-demonstration', false, null, async (page) => { await next('Envoyer un fichier Word ou Excel')(page); await sendFile(page); }],
  ['vie-responsable-sans-lien', '/programme', false],
  ['plateforme-accueil', '/admin/plateforme', true],
  ['plateforme-paroisses', '/admin/paroisses', true],
  ['plateforme-paroisse', '/admin/paroisses/p1', true],
  ['plateforme-paroisse-fermee', '/admin/paroisses/p3', true],
  ['plateforme-paroisse-ajout', '/admin/paroisses/nouvelle', true],
  ['plateforme-paroisse-modifier', '/admin/paroisses/p1/modifier', true],
  ['plateforme-inscriptions', '/admin/inscriptions-paroisse', true],
  ['plateforme-inscription', '/admin/inscriptions-paroisse/i1', true],
  ['plateforme-inscription-acceptee', '/admin/inscriptions-paroisse/i2', true],
  ['plateforme-abonnements', '/admin/abonnements', true],
  ['plateforme-virements', '/admin/reversements', true],
  ['plateforme-virement', '/admin/reversements', true, null, (page) => page.locator('button.row-link').first().click()],
  ['plateforme-a-verifier', '/admin/paiements-a-verifier', true],
  ['plateforme-a-verifier-fiche', '/admin/paiements-a-verifier', true, null, (page) => page.locator('button.row-link').first().click()],
  ['plateforme-gains', '/admin/gains', true],
  ['plateforme-demandes', '/admin/demandes-plateforme', true],
  ['plateforme-journal', '/admin/journal-administratif', true, null, (page) => page.getByText('Filtrer ou télécharger').click()],
  ['plateforme-suivi', '/admin/suivi-technique', true],
  ['plateforme-suivi-activite', '/admin/suivi-technique', true, null, next('Activité')],
  ['plateforme-suivi-arrets', '/admin/suivi-technique', true, null, next('Arrêts et tâches')],
  ['plateforme-utilisateurs', '/admin/utilisateurs', true],
  ['plateforme-utilisateur', '/admin/utilisateurs/u2/modifier', true],
  ['plateforme-nomination', '/admin/utilisateurs/u2/nomination', true],
  ['plateforme-utilisateur-ajout', '/admin/utilisateurs/nouveau', true],
  ['plateforme-doyennes', '/admin/doyennes', true],
  ['plateforme-doyenne', '/admin/doyennes', true, null, next('Ajouter un doyenné')],
  ['plateforme-formules', '/admin/tarification-saas', true],
  ['plateforme-formule', '/admin/tarification-saas', true, null, next('Ajouter une formule')],
  ['plateforme-paiements', '/admin/types-paiement', true],
  ['plateforme-modele', '/admin/catalogue-modele', true],
].filter(([name]) => !ONLY.length || ONLY.some((o) => name.includes(o)));

const VIEWS = [
  { id: 'mobile', width: 360, height: 740, theme: 'light' },
  { id: 'mobile-sombre', width: 360, height: 740, theme: 'dark' },
  { id: 'ordinateur', width: 1280, height: 800, theme: 'light' },
];

/* ── Mesures, exécutées dans la page ── */
function measure() {
  const found = [];
  const add = (rule, level, el, detail) => {
    const cls = typeof el?.className === 'string' ? el.className.trim().split(/\s+/)[0] : '';
    found.push({ rule, level, detail, where: el ? `${el.closest('header, footer, nav, aside, [role=dialog]')?.tagName.toLowerCase().concat(' ') ?? ''}${el.tagName.toLowerCase()}${el.id ? `#${el.id}` : cls ? `.${cls}` : ''}` : 'page' });
  };
  const text = (el) => (el.innerText || el.value || '').trim().replace(/\s+/g, ' ').slice(0, 60);
  const visible = (el) => {
    const r = el.getBoundingClientRect();
    return r.width > 1 && r.height > 1 && r.right > 0 && r.left < innerWidth
      && el.checkVisibility({ opacityProperty: true, visibilityProperty: true });
  };
  const all = (sel) => [...document.querySelectorAll(sel)].filter(visible);

  const over = document.documentElement.scrollWidth - innerWidth;
  if (/403 · Accès refusé/.test(document.body.innerText)) add('page-refusee', 'bloquant', null, 'l’écran attendu ne s’affiche pas');
  if (over > 1) add('debordement-horizontal', 'bloquant', null, `${over}px de trop`);
  const h1 = all('h1');
  if (h1.length !== 1) add('titre-h1', 'mineur', null, `${h1.length} h1 visible(s), 1 attendu`);

  for (const el of all('button, a[href], [role=button], input:not([type=hidden]), select, textarea')) {
    // Exception WCAG 2.5.8 : lien dans une phrase. Case à cocher : la cible est son label.
    if (el.tagName === 'A' && getComputedStyle(el).display === 'inline') continue;
    const target = el.matches('[type=checkbox],[type=radio]') ? el.closest('label') || el : el;
    if (target.classList.contains('skip-link')) continue;
    const r = target.getBoundingClientRect();
    const size = `${Math.round(r.width)}×${Math.round(r.height)}px « ${text(target) || el.getAttribute('aria-label') || ''} »`;
    if (r.width < 23.5 || r.height < 23.5) add('cible-sous-24px', 'majeur', el, size);
    else if (innerWidth < 600 && (r.width < 43.5 || r.height < 43.5)) add('cible-sous-44px', 'mineur', el, size);
  }

  for (const el of all('input:not([type=hidden]):not([type=checkbox]):not([type=radio]), select, textarea')) {
    if (innerWidth < 600 && parseFloat(getComputedStyle(el).fontSize) < 16) add('champ-sous-16px', 'majeur', el, `${getComputedStyle(el).fontSize} : zoom automatique sur iPhone`);
  }
  for (const el of all('input:not([type=hidden]), select, textarea')) {
    if (!el.labels?.length && !el.getAttribute('aria-label') && !el.getAttribute('aria-labelledby')) add('champ-sans-label', 'majeur', el, el.placeholder ? `placeholder seul : « ${el.placeholder} »` : 'aucun nom accessible');
  }
  for (const el of all('button, a[href]')) {
    if (!text(el) && !el.textContent.trim() && !el.getAttribute('aria-label') && !el.getAttribute('aria-labelledby') && !el.title && !el.querySelector('img[alt]:not([alt=""])')) add('bouton-sans-nom', 'majeur', el, 'aucun nom accessible');
  }

  // Barres fixes ou collantes : part de l'écran réellement masquée une fois la page défilée (union, sans double compte).
  if (innerWidth < 600 && document.documentElement.scrollHeight > innerHeight + 200) {
    const y0 = scrollY;
    const candidates = all('body *').filter((el) => ['fixed', 'sticky'].includes(getComputedStyle(el).position) && !el.closest('[role=dialog], .sidebar'));
    const at = (y) => { window.scrollTo({ top: y, behavior: 'instant' }); return candidates.map((el) => el.getBoundingClientRect()); };
    const [a, b] = [at(250), at(200)];
    // Collée = ne bouge pas quand la page défile.
    const stuck = candidates.filter((_, k) => Math.abs(a[k].top - b[k].top) < 1 && b[k].height < innerHeight * 0.9);
    const rects = stuck.map((el) => el.getBoundingClientRect());
    let hidden = 0;
    for (let y = 0; y < innerHeight; y += 1) if (rects.some((r) => r.top <= y && r.bottom > y)) hidden += 1;
    window.scrollTo({ top: y0, behavior: 'instant' });
    if (hidden > innerHeight * 0.25) add('barres-fixes-envahissantes', 'majeur', stuck.at(-1), `${Math.round(hidden / innerHeight * 100)} % de la hauteur de l’écran masqués (max 25 %)`);
  }

  const main = document.querySelector('main') || document.body;
  const primaries = all('.btn-primary').filter((b) => main.contains(b));
  const firstScreen = primaries.filter((b) => b.getBoundingClientRect().top < innerHeight);
  if (firstScreen.length > 1) add('actions-principales-multiples', 'mineur', null, firstScreen.map(text).join(' | '));

  /* Texte : jargon, codes internes, taille, contraste */
  const JARGON = /\b(webhook|API|HTTP \d+|payload|token|tenant|multi-tenant|SaaS|OTP|checkout|en session|undefined|null|NaN)\b/;
  const RAW = /\b[A-Z]{2,}(?:_[A-Z]{2,})+\b/;
  const parse = (c) => { const m = c.match(/[\d.]+/g)?.map(Number); return m && /^rgb/.test(c) ? [m[0], m[1], m[2], m[3] ?? 1] : null; };
  const lum = ([r, g, b]) => { const f = (v) => ((v /= 255) <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4); return 0.2126 * f(r) + 0.7152 * f(g) + 0.0722 * f(b); };
  // Fond opaque le plus proche ; null (non mesuré) si image, dégradé ou transparence partielle.
  const background = (el) => {
    for (let n = el; n; n = n.parentElement) {
      const s = getComputedStyle(n);
      // Une image posée derrière (frère en position absolue) fausse le fond : non mesurable.
      if ([...(n.parentElement?.children || [])].some((sib) => {
        if (sib === n || getComputedStyle(sib).position !== 'absolute') return false;
        const r = sib.getBoundingClientRect(); const t = el.getBoundingClientRect();
        return r.width && r.left <= t.left && r.right >= t.right && r.top <= t.top && r.bottom >= t.bottom;
      })) return null;
      // Le dégradé de page est très proche de sa couleur unie --bg : on mesure sur celle-ci.
      const isPage = n.id === 'root' || n === document.body || n === document.documentElement;
      if (s.backgroundImage !== 'none' && !isPage) return null;
      const c = parse(s.backgroundColor);
      if (!c) return null;
      if (c[3] === 1) return c;
      if (c[3] > 0) return null;
    }
    return null;
  };
  let unmeasured = 0;
  const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
  while (walker.nextNode()) {
    const t = walker.currentNode.textContent.trim();
    const el = walker.currentNode.parentElement;
    if (t.length < 2 || !el || el.closest('script,style,noscript') || !visible(el)) continue;
    const jargon = t.match(JARGON) || t.match(RAW);
    if (jargon) add('jargon', 'majeur', el, `« ${jargon[0]} » dans « ${t.slice(0, 90)} »`);
    const s = getComputedStyle(el);
    const px = parseFloat(s.fontSize);
    if (px < 12) add('texte-sous-12px', 'mineur', el, `${px.toFixed(1)}px « ${t.slice(0, 40)} »`);
    if (el.closest(':disabled,[aria-disabled=true]')) continue;
    const bg = background(el); const fg = parse(s.color);
    if (!bg || !fg || fg[3] < 1) { unmeasured += 1; continue; }
    const [a, b] = [lum(fg), lum(bg)];
    const ratio = (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    const large = px >= 24 || (px >= 18.66 && Number(s.fontWeight) >= 700);
    if (ratio < (large ? 3 : 4.5)) add('contraste', 'majeur', el, `${ratio.toFixed(2)}:1 « ${t.slice(0, 40)} »`);
  }
  return { found, unmeasured, height: Math.round(document.documentElement.scrollHeight / innerHeight * 10) / 10 };
}

/* ── Exécution ── */
const browser = await chromium.launch();
const results = [];
async function run([name, path, authed = false, draft = null, prepare = null], view) {
  const platform = name.startsWith('plateforme-');
  const ctx = await browser.newContext({ viewport: { width: view.width, height: view.height }, colorScheme: view.theme, reducedMotion: 'reduce', locale: 'fr-FR', timezoneId: 'Africa/Lome' });
  await ctx.addInitScript(({ code, draft, authed, user, parishes }) => {
    for (const k of ['ms_nav_tracking_code', 'ms_nav_payment_code', 'ms_nav_invoice_code']) sessionStorage.setItem(k, code);
    sessionStorage.setItem('public_demande_dernier_resultat', JSON.stringify({ codeSuivie: code, statutPaiement: 'NON_PAYE', modePaiement: 'TMONEY' }));
    if (draft) sessionStorage.setItem('public_demande_draft_v4', JSON.stringify(draft));
    if (authed) {
      localStorage.setItem('church_auth_session', '1');
      localStorage.setItem('church_auth_user', JSON.stringify(user));
      localStorage.setItem('paroisses', JSON.stringify(parishes));
    }
  }, { code: CODE, draft, authed, user: platform ? platformUser : (personaOf(name) || user), parishes: platform ? [] : [parishOf(name)] });
  const page = await ctx.newPage();
  page.setDefaultTimeout(8000);
  await page.route('**/*', (route) => {
    const url = new URL(route.request().url());
    const api = url.pathname.startsWith('/api/') || url.origin !== new URL(BASE).origin;
    if (!api) return route.continue();
    if (!['fetch', 'xhr', 'eventsource', 'preflight'].includes(route.request().resourceType())) return route.abort();
    const headers = { 'Access-Control-Allow-Origin': BASE, 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': '*' };
    const body = mock(url.pathname + url.search, authed, platform, personaOf(name), parishOf(name), route.request().method());
    return route.fulfill({ status: body === null ? 401 : 200, contentType: 'application/json', headers, body: JSON.stringify(body ?? {}) });
  });
  const row = { screen: name, view: view.id };
  try {
    await page.goto(BASE + path, { waitUntil: 'load', timeout: 30000 });
    await page.locator('h1').first().waitFor({ timeout: 15000 });
    if (prepare) await prepare(page);
    await page.waitForTimeout(900);
    row.landed = new URL(page.url()).pathname;
    Object.assign(row, await page.evaluate(measure));
    // Deux captures : ce que la personne voit vraiment, puis toute la page (les barres fixes y sont mal placées).
    await page.screenshot({ path: join(OUT, `${name}--${view.id}--ecran.png`) });
    await page.screenshot({ path: join(OUT, `${name}--${view.id}.png`), fullPage: true });
  } catch (e) {
    row.error = String(e.message).split('\n')[0];
  }
  await ctx.close().catch(() => {});
  results.push(row);
}
const jobs = SCREENS.flatMap((s) => VIEWS.map((v) => () => run(s, v)));
await Promise.all(Array.from({ length: 4 }, async () => { while (jobs.length) await jobs.shift()(); }));
await browser.close();

/* ── Rapport : un même défaut sur plusieurs écrans = une ligne ── */
const RANK = { bloquant: 0, majeur: 1, mineur: 2 };
const groups = new Map();
for (const r of results) for (const f of r.found || []) {
  const key = `${f.rule}|${f.where}|${['jargon', 'champ-sans-label'].includes(f.rule) ? f.detail : ''}`;
  const g = groups.get(key) || { ...f, screens: new Set(), views: new Set() };
  g.screens.add(r.screen); g.views.add(r.view); groups.set(key, g);
}
const rows = [...groups.values()].sort((a, b) => RANK[a.level] - RANK[b.level] || b.screens.size - a.screens.size);
const errors = results.filter((r) => r.error);
const count = (l) => rows.filter((r) => r.level === l).length;
const cell = (s) => String(s).replace(/\|/g, '/');
const md = [
  '# Contrôle UX mesuré', '',
  `${results.length - errors.length}/${results.length} rendus mesurés · ${count('bloquant')} bloquant(s), ${count('majeur')} majeur(s), ${count('mineur')} mineur(s).`,
  `Textes sur dégradé, image ou transparence, contraste NON mesuré : ${results.reduce((n, r) => n + (r.unmeasured || 0), 0)} (à vérifier sur les captures).`, '',
  ...(errors.length ? ['## Écrans non mesurés', '', ...errors.map((r) => `- ${r.screen} (${r.view}) : ${r.error}`), ''] : []),
  '| Niveau | Règle | Élément | Exemple | Écrans | Vues |', '|---|---|---|---|---|---|',
  ...rows.map((r) => `| ${r.level} | ${r.rule} | \`${r.where}\` | ${cell(r.detail)} | ${[...r.screens].join(', ')} | ${[...r.views].join(', ')} |`), '',
  '## Longueur des pages sur mobile (en hauteurs d’écran)', '',
  ...results.filter((r) => r.view === 'mobile' && r.height).sort((a, b) => b.height - a.height).map((r) => `- ${r.screen} : ${r.height}`), '',
].join('\n');
writeFileSync(join(OUT, 'rapport.md'), md);
writeFileSync(join(OUT, 'rapport.json'), JSON.stringify(results, null, 1));
console.log(`${results.length - errors.length}/${results.length} rendus mesurés ; ${count('bloquant')} bloquant(s), ${count('majeur')} majeur(s), ${count('mineur')} mineur(s).`);
for (const r of errors) console.log(`NON MESURÉ ${r.screen} (${r.view}) : ${r.error}`);
console.log(`Rapport : ${join(OUT, 'rapport.md')} · captures : ${OUT}`);
