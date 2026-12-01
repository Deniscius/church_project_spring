import React, { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { useTenant } from '../../../hooks/useTenant';
import { usePermissions } from '../../../hooks/usePermissions';
import { PERMISSIONS } from '../../../constants/roles';
import { liturgyRequest } from '../../../services/liturgy.service';
import AppButton from '../../../components/ui/AppButton';
import AppInput from '../../../components/ui/AppInput';
import AppCard from '../../../components/ui/AppCard';
import PageHeader from '../../../components/ui/PageHeader';
import './liturgy-planning.css';

const KINDS = { MASS: 'Messe', ADORATION: 'Adoration', CONFESSION: 'Confessions', MEETING: 'Réunion', PASSION: 'Passion', OTHER: 'Autre office' };
const STATES = { DRAFT: 'Brouillon', PUBLISHED: 'Publié', CANCELLED: 'Annulé' };
const PERSON_KINDS = { PRIEST: 'Prêtre', PERSON: 'Personne', GROUP: 'Groupe' };
const dateLabel = value => new Date(value).toLocaleString('fr-FR', { dateStyle: 'medium', timeStyle: 'short' });
function Field({ label, children }) { const id = React.useId(); return <div className="liturgy-field"><label htmlFor={id}>{label}</label>{React.cloneElement(children, { id })}</div>; }
function Options({ values }) { return Object.entries(values).map(([value, text]) => <option key={value} value={value}>{text}</option>); }

function EventEditor({ event, participants, roles, save, close, busy }) {
  const [draft, setDraft] = useState(() => ({ ...event, version: event.version ?? 0 }));
  const [links, setLinks] = useState(event.assignments || []);
  const [reason, setReason] = useState('');
  const change = (name, value) => setDraft(old => ({ ...old, [name]: value }));
  return <AppCard><h2>{event.id ? 'Modifier le brouillon' : 'Préparer une célébration'}</h2>
    <form className="liturgy-grid" onSubmit={e => { e.preventDefault(); save(event.id ? `/evenements/${event.id}` : '/evenements', event.id ? 'PUT' : 'POST', { title: draft.title, kind: draft.kind, startsAt: draft.startsAt, endsAt: draft.endsAt, place: draft.place, version: draft.version }, close); }}>
      <Field label="Titre"><AppInput required maxLength={150} value={draft.title} onChange={e => change('title', e.target.value)} /></Field>
      <Field label="Type"><select className="input" value={draft.kind} onChange={e => change('kind', e.target.value)}><Options values={KINDS} /></select></Field>
      <Field label="Début (heure de la paroisse)"><AppInput type="datetime-local" required value={draft.startsAt} onChange={e => change('startsAt', e.target.value)} /></Field>
      <Field label="Fin"><AppInput type="datetime-local" required value={draft.endsAt} min={draft.startsAt} onChange={e => change('endsAt', e.target.value)} /></Field>
      <Field label="Lieu"><AppInput required maxLength={150} value={draft.place} onChange={e => change('place', e.target.value)} /></Field>
      <div className="liturgy-actions"><AppButton type="submit" disabled={busy}>Enregistrer les horaires</AppButton><AppButton type="button" variant="secondary" onClick={close}>Fermer</AppButton></div>
    </form>
    {event.id && <form onSubmit={e => { e.preventDefault(); save(`/evenements/${event.id}/affectations`, 'PUT', { version: draft.version, assignments: links, reason }, close); }}>
      <h3>Équipe liturgique</h3><p>Plusieurs lecteurs peuvent partager un service. Chaque remplacement est conservé dans l’historique.</p>
      {links.map((link, index) => <div className="liturgy-assignment" key={index}>
        <Field label={`Service ${index + 1}`}><select className="input" required value={link.roleCode} onChange={e => setLinks(old => old.map((a, i) => i === index ? { ...a, roleCode: e.target.value } : a))}><option value="">Choisir un service</option>{roles.map(r => <option key={r.code} value={r.code}>{r.label}</option>)}</select></Field>
        <Field label={`Intervenant ${index + 1}`}><select className="input" required value={link.participantId} onChange={e => setLinks(old => old.map((a, i) => i === index ? { ...a, participantId: e.target.value } : a))}><option value="">Choisir un intervenant</option>{participants.filter(p => p.active).map(p => <option key={p.id} value={p.id}>{p.name}</option>)}</select></Field>
        <AppButton type="button" variant="secondary" onClick={() => setLinks(old => old.filter((_, i) => i !== index))}>Retirer</AppButton>
      </div>)}
      <div className="liturgy-actions"><AppButton type="button" variant="secondary" disabled={links.length >= 100} onClick={() => setLinks(old => [...old, { roleCode: '', participantId: '' }])}>Ajouter une affectation</AppButton></div>
      <Field label="Motif de la révision"><AppInput required maxLength={250} value={reason} onChange={e => setReason(e.target.value)} /></Field>
      <AppButton type="submit" disabled={busy}>Enregistrer l’équipe</AppButton>
    </form>}
  </AppCard>;
}

function Planning({ parishId, month }) {
  const { has } = usePermissions();
  const editable = has(PERMISSIONS.SCHEDULE_MANAGE);
  const [editor, setEditor] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [history, setHistory] = useState(null);
  const [person, setPerson] = useState({ name: '', kind: 'PERSON' });
  const [role, setRole] = useState({ code: '', label: '' });
  const [absence, setAbsence] = useState({ participantId: '', startsAt: '', endsAt: '' });
  const from = `${month}-01`;
  const to = `${month}-${new Date(Number(month.slice(0, 4)), Number(month.slice(5)), 0).getDate()}`;
  const { data, isPending, error: loadError, refetch, isFetching } = useQuery({
    queryKey: ['liturgy', parishId, month], queryFn: () => liturgyRequest(parishId, `?from=${from}&to=${to}`), refetchInterval: 30000,
  });
  async function save(path, method, body, after) {
    if (busy) return;
    setBusy(true); setError(''); setNotice('');
    try { await liturgyRequest(parishId, path, method, body); after?.(); await refetch(); setNotice('Programme enregistré.'); }
    catch (e) { setError(e.message || 'Impossible d’enregistrer le programme.'); }
    finally { setBusy(false); }
  }
  async function viewHistory(id) {
    setError('');
    try { setHistory(await liturgyRequest(parishId, `/evenements/${id}/historique`)); }
    catch (e) { setError(e.message); }
  }
  if (isPending) return <p role="status">Chargement du planning…</p>;
  if (loadError) return <div role="alert"><p>{loadError.message}</p><AppButton onClick={() => refetch()}>Réessayer</AppButton></div>;
  const { events, participants, roles, absences } = data;
  const name = id => participants.find(p => p.id === id)?.name || 'Intervenant';
  const service = code => roles.find(r => r.code === code)?.label || code;
  return <>
    <div className="liturgy-summary"><span><strong>{events.length}</strong> célébrations et offices</span><span><strong>{events.filter(e => e.status === 'PUBLISHED').length}</strong> publiés</span><span><strong>{participants.length}</strong> intervenants</span></div>
    <p className="muted">Heures de la paroisse (Africa/Lome). Actualisation toutes les 30 secondes ; les formulaires en cours sont conservés. La publication est visible aux utilisateurs autorisés de la paroisse.</p>
    <div className="liturgy-actions"><AppButton variant="secondary" disabled={isFetching} onClick={() => refetch()}>Actualiser</AppButton>{editable && <AppButton onClick={() => { setError(''); setEditor({ title: '', kind: 'MASS', startsAt: `${from}T06:00`, endsAt: `${from}T07:00`, place: '', version: 0 }); }}>Nouvelle célébration</AppButton>}</div>
    {error && <p className="liturgy-error" role="alert">{error}</p>}{notice && <p role="status">{notice}</p>}
    {editor && <EventEditor key={editor.id || 'new'} event={editor} participants={participants} roles={roles} save={save} busy={busy} close={() => setEditor(null)} />}
    <div className="liturgy-events">{events.length === 0 && <AppCard><h2>Le mois est encore libre</h2><p>Préparez les célébrations, puis affectez leurs équipes avant publication.</p></AppCard>}{events.map(event => <AppCard key={event.id}>
      <div className="liturgy-event-heading"><div><span className={`liturgy-state liturgy-state-${event.status.toLowerCase()}`}>{STATES[event.status]}</span><h2>{event.title}</h2><p>{KINDS[event.kind]} · {event.place}</p></div><div><strong>{dateLabel(event.startsAt)}</strong><p>jusqu’au {dateLabel(event.endsAt)}</p></div></div>
      <ul>{event.assignments.map(a => <li key={`${a.roleCode}-${a.participantId}`}><strong>{service(a.roleCode)}</strong> : {name(a.participantId)}</li>)}</ul>
      {!event.assignments.length && <p>Aucune équipe affectée.</p>}
      <div className="liturgy-actions"><AppButton variant="secondary" onClick={() => viewHistory(event.id)}>Historique</AppButton>
        {editable && event.status === 'DRAFT' && <><AppButton disabled={busy} onClick={() => setEditor(event)}>Horaires et équipe</AppButton><AppButton disabled={busy} onClick={() => save(`/evenements/${event.id}/statut`, 'PUT', { version: event.version, status: 'PUBLISHED' })}>Publier</AppButton></>}
        {editable && event.status === 'PUBLISHED' && <AppButton disabled={busy} variant="secondary" onClick={() => save(`/evenements/${event.id}/statut`, 'PUT', { version: event.version, status: 'DRAFT' })}>Repasser en brouillon</AppButton>}
        {editable && event.status !== 'CANCELLED' && <AppButton disabled={busy} variant="secondary" onClick={() => { if (window.confirm('Annuler cet événement ? Son historique sera conservé.')) save(`/evenements/${event.id}/statut`, 'PUT', { version: event.version, status: 'CANCELLED' }); }}>Annuler l’événement</AppButton>}
      </div>
    </AppCard>)}</div>
    {history && <AppCard><h2>Historique des affectations</h2><AppButton variant="secondary" onClick={() => setHistory(null)}>Fermer l’historique</AppButton>{!history.length && <p>Aucune révision.</p>}{history.map(h => <div key={h.version}><h3>Version {h.version} · {dateLabel(h.createdAt)}</h3><p>{h.reason}</p><p>Avant : {h.before.map(a => `${service(a.roleCode)} — ${name(a.participantId)}`).join(' ; ') || 'Aucune affectation'}</p><p>Après : {h.after.map(a => `${service(a.roleCode)} — ${name(a.participantId)}`).join(' ; ') || 'Aucune affectation'}</p></div>)}</AppCard>}
    {editable && <div className="liturgy-tools">
      <AppCard><h2>Intervenants</h2><p>Un intervenant n’a pas besoin d’un compte de connexion.</p><form onSubmit={e => { e.preventDefault(); save('/intervenants', 'POST', person, () => setPerson({ name: '', kind: 'PERSON' })); }}>
        <Field label="Nom de la personne ou du groupe"><AppInput required maxLength={150} value={person.name} onChange={e => setPerson({ ...person, name: e.target.value })} /></Field>
        <Field label="Catégorie"><select className="input" value={person.kind} onChange={e => setPerson({ ...person, kind: e.target.value })}><Options values={PERSON_KINDS} /></select></Field><AppButton type="submit" disabled={busy}>Ajouter l’intervenant</AppButton>
      </form><ul>{participants.map(p => <li key={p.id}>{p.name} · {PERSON_KINDS[p.kind]}</li>)}</ul></AppCard>
      <AppCard><h2>Indisponibilités</h2><form onSubmit={e => { e.preventDefault(); save('/indisponibilites', 'POST', absence, () => setAbsence({ participantId: '', startsAt: '', endsAt: '' })); }}>
        <Field label="Intervenant"><select className="input" required value={absence.participantId} onChange={e => setAbsence({ ...absence, participantId: e.target.value })}><option value="">Choisir</option>{participants.map(p => <option key={p.id} value={p.id}>{p.name}</option>)}</select></Field>
        <Field label="Absent à partir de"><AppInput type="datetime-local" required value={absence.startsAt} onChange={e => setAbsence({ ...absence, startsAt: e.target.value })} /></Field>
        <Field label="Jusqu’au"><AppInput type="datetime-local" required min={absence.startsAt} value={absence.endsAt} onChange={e => setAbsence({ ...absence, endsAt: e.target.value })} /></Field><AppButton type="submit" disabled={busy}>Enregistrer l’indisponibilité</AppButton>
      </form><ul>{absences.map(a => <li key={a.id}>{name(a.participantId)} : {dateLabel(a.startsAt)} — {dateLabel(a.endsAt)} <AppButton disabled={busy} variant="secondary" onClick={() => save(`/indisponibilites/${a.id}`, 'DELETE')}>Retirer</AppButton></li>)}</ul></AppCard>
      <AppCard><h2>Services liturgiques</h2><p>Ajoutez un service selon les usages de votre paroisse.</p><form onSubmit={e => { e.preventDefault(); save('/roles', 'PUT', role, () => setRole({ code: '', label: '' })); }}>
        <Field label="Code (lettres majuscules, chiffres ou _) "><AppInput required pattern="[A-Z][A-Z0-9_]{0,39}" maxLength={40} value={role.code} onChange={e => setRole({ ...role, code: e.target.value })} /></Field>
        <Field label="Libellé"><AppInput required maxLength={100} value={role.label} onChange={e => setRole({ ...role, label: e.target.value })} /></Field><AppButton type="submit" disabled={busy}>Enregistrer le service</AppButton>
      </form></AppCard>
    </div>}
  </>;
}
export default function LiturgyPlanningPage() {
  const { activeParish } = useTenant();
  const [month, setMonth] = useState(() => new Date().toLocaleDateString('en-CA', { timeZone: 'Africa/Lome' }).slice(0, 7));
  return <div className="liturgy-page"><PageHeader title="Planning liturgique" subtitle="Préparer les célébrations et réunir leurs équipes." />
    <div className="liturgy-actions"><Field label="Mois du programme"><AppInput type="month" required value={month} onChange={e => { if (e.target.value) setMonth(e.target.value); }} /></Field><Link to="/admin/horaires">Horaires et intentions</Link></div>
    {activeParish?.id ? <Planning key={`${activeParish.id}-${month}`} parishId={activeParish.id} month={month} /> : <p>Sélectionnez une paroisse.</p>}
  </div>;
}
