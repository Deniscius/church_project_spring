import React, { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { useTenant } from '../../../hooks/useTenant';
import { usePermissions } from '../../../hooks/usePermissions';
import { PERMISSIONS } from '../../../constants/roles';
import { liturgyRequest } from '../../../services/liturgy.service';
import AppButton from '../../../components/ui/AppButton';
import AppInput from '../../../components/ui/AppInput';
import AppDialog from '../../../components/ui/AppDialog';
import AppCard from '../../../components/ui/AppCard';
import PageHeader from '../../../components/ui/PageHeader';
import './liturgy-planning.css';
import LiturgicalParticipants from './LiturgicalParticipants';

const KINDS = { MASS: 'Messe', ADORATION: 'Adoration', CONFESSION: 'Confessions', MEETING: 'Réunion', PASSION: 'Passion', OTHER: 'Autre office' };
const STATES = { DRAFT: 'Brouillon', PUBLISHED: 'Publié', CANCELLED: 'Annulé' };
const dateLabel = value => new Date(value).toLocaleString('fr-FR', { dateStyle: 'medium', timeStyle: 'short' });
function Field({ label, children }) { const id = React.useId(); return <div className="liturgy-field"><label htmlFor={id}>{label}</label>{React.cloneElement(children, { id })}</div>; }
function Options({ values }) { return Object.entries(values).map(([value, text]) => <option key={value} value={value}>{text}</option>); }

function EventEditor({ event, participants, roles, save, close, busy }) {
  const [draft, setDraft] = useState(() => ({ ...event, version: event.version ?? 0 }));
  const [links, setLinks] = useState(event.assignments || []);
  const [reason, setReason] = useState('');
  const change = (name, value) => setDraft(old => ({ ...old, [name]: value }));
  return <AppCard><h2>{event.id ? 'Modifier le brouillon' : 'Préparer une célébration'}</h2>
    {event.sourceHoraireId && <p>Cette messe suit le programme paroissial. Modifiez sa date, son heure ou son libellé dans Horaires. La durée et le lieu restent ajustables ici ; la durée initiale d’une heure est indicative.</p>}
    <form className="liturgy-grid" onSubmit={e => { e.preventDefault(); save(event.id ? `/evenements/${event.id}` : '/evenements', event.id ? 'PUT' : 'POST', { title: draft.title, kind: draft.kind, startsAt: draft.startsAt, endsAt: draft.endsAt, place: draft.place, version: draft.version }, close); }}>
      <Field label="Titre"><AppInput required maxLength={150} readOnly={Boolean(event.sourceHoraireId)} value={draft.title} onChange={e => change('title', e.target.value)} /></Field>
      <Field label="Type"><select className="input" disabled={Boolean(event.sourceHoraireId)} value={draft.kind} onChange={e => change('kind', e.target.value)}><Options values={event.sourceHoraireId || event.kind === 'MASS' ? KINDS : Object.fromEntries(Object.entries(KINDS).filter(([key]) => key !== 'MASS'))} /></select></Field>
      <Field label="Début (heure de la paroisse)"><AppInput type="datetime-local" required readOnly={Boolean(event.sourceHoraireId)} value={draft.startsAt} onChange={e => change('startsAt', e.target.value)} /></Field>
      <Field label="Fin"><AppInput type="datetime-local" required value={draft.endsAt} min={draft.startsAt} onChange={e => change('endsAt', e.target.value)} /></Field>
      <Field label="Lieu"><AppInput required maxLength={150} value={draft.place} onChange={e => change('place', e.target.value)} /></Field>
      <div className="liturgy-actions"><AppButton type="submit" disabled={busy}>Enregistrer les horaires</AppButton><AppButton type="button" variant="secondary" onClick={close}>Fermer</AppButton></div>
    </form>
    {event.id && <form onSubmit={e => { e.preventDefault(); save(`/evenements/${event.id}/affectations`, 'PUT', { version: draft.version, assignments: links, reason }, close); }}>
      <h3>Équipe liturgique</h3><p>Plusieurs lecteurs peuvent partager un service. Chaque remplacement est conservé dans l’historique.</p>
      {links.map((link, index) => <div className="liturgy-assignment" key={index}>
        <Field label={`Service ${index + 1}`}><select className="input" required value={link.roleCode} onChange={e => setLinks(old => old.map((a, i) => i === index ? { ...a, roleCode: e.target.value, participantId: '' } : a))}><option value="">Choisir un service</option>{roles.map(r => <option key={r.code} value={r.code}>{r.label}</option>)}</select></Field>
        <Field label={`Intervenant ${index + 1}`}><select className="input" required value={link.participantId} onChange={e => setLinks(old => old.map((a, i) => i === index ? { ...a, participantId: e.target.value } : a))}><option value="">Choisir un intervenant</option>{participants.filter(p => p.active && (!link.roleCode || (p.serviceCodes || []).includes(link.roleCode))).map(p => <option key={p.id} value={p.id}>{p.name}</option>)}</select></Field>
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
  const [toCancel, setToCancel] = useState(null);
  const [role, setRole] = useState(() => ({ code: `S_${crypto.randomUUID().replaceAll('-', '').toUpperCase()}`, label: '' }));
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
    <p className="muted">Les messes viennent des horaires de la paroisse. Si un horaire change, l’équipe est conservée et la messe repasse en brouillon pour vérification.</p>
    <div className="liturgy-actions"><AppButton variant="secondary" disabled={isFetching} onClick={() => refetch()}>Actualiser</AppButton>{editable && <AppButton onClick={() => { setError(''); setEditor({ title: '', kind: 'OTHER', startsAt: `${from}T06:00`, endsAt: `${from}T07:00`, place: '', version: 0 }); }}>Ajouter un office hors programme</AppButton>}</div>
    {error && <p className="liturgy-error" role="alert">{error}</p>}{notice && <p role="status">{notice}</p>}
    {editor && <EventEditor key={editor.id || 'new'} event={editor} participants={participants} roles={roles} save={save} busy={busy} close={() => setEditor(null)} />}
    <div className="liturgy-events">{events.length === 0 && <AppCard><h2>Le mois est encore libre</h2><p>Configurez les horaires de la paroisse ; les messes à venir apparaîtront ici pour préparer leurs équipes.</p></AppCard>}{events.map(event => <AppCard key={event.id}>
      <div className="liturgy-event-heading"><div><span className={`liturgy-state liturgy-state-${event.status.toLowerCase()}`}>{STATES[event.status]}</span><h2>{event.title}</h2><p>{KINDS[event.kind]} · {event.place}</p></div><div><strong>{dateLabel(event.startsAt)}</strong><p>jusqu’{event.endsAt.slice(0, 10) === event.startsAt.slice(0, 10) ? `à ${event.endsAt.slice(11, 16)}` : `au ${dateLabel(event.endsAt)}`}</p></div></div>
      {event.sourceHoraireId && <p className={event.sourceState === 'SYNCED' ? 'muted' : 'liturgy-error'}>{event.sourceState === 'REMOVED' ? 'Créneau retiré du programme. L’équipe et son historique sont conservés.' : event.sourceState === 'REVIEW' ? 'Le programme a changé : vérifiez les conflits ou indisponibilités de cette équipe.' : ''}</p>}
      {!event.sourceHoraireId && event.kind === 'MASS' && <p className="liturgy-error">Ancienne messe non reliée : vérifiez son créneau avec le programme paroissial avant publication.</p>}
      <ul>{event.assignments.map(a => <li key={`${a.roleCode}-${a.participantId}`}><strong>{service(a.roleCode)}</strong> : {name(a.participantId)}</li>)}</ul>
      {!event.assignments.length && <p>Aucune équipe affectée.</p>}
      <div className="liturgy-actions"><AppButton variant="secondary" onClick={() => viewHistory(event.id)}>Historique</AppButton>
        {editable && event.status === 'DRAFT' && event.sourceState !== 'REMOVED' && <><AppButton disabled={busy} variant="secondary" onClick={() => setEditor(event)}>Horaires et équipe</AppButton><AppButton disabled={busy} variant="secondary" onClick={() => save(`/evenements/${event.id}/statut`, 'PUT', { version: event.version, status: 'PUBLISHED' })}>Publier</AppButton></>}
        {editable && event.status === 'PUBLISHED' && <AppButton disabled={busy} variant="secondary" onClick={() => save(`/evenements/${event.id}/statut`, 'PUT', { version: event.version, status: 'DRAFT' })}>Repasser en brouillon</AppButton>}
        {editable && event.status !== 'CANCELLED' && !event.sourceHoraireId && <AppButton disabled={busy} variant="secondary" onClick={() => setToCancel(event)}>Annuler l’événement</AppButton>}
      </div>
    </AppCard>)}</div>
    <AppDialog open={Boolean(toCancel)} title="Annuler l’événement" confirmLabel="Annuler l’événement" cancelLabel="Garder l’événement" danger busy={busy}
      onCancel={() => setToCancel(null)}
      onConfirm={async () => { await save(`/evenements/${toCancel.id}/statut`, 'PUT', { version: toCancel.version, status: 'CANCELLED' }); setToCancel(null); }}>
      <p style={{ margin: 0 }}>Annuler « {toCancel?.title} » du {toCancel ? dateLabel(toCancel.startsAt) : ''} ? Son historique sera conservé.</p>
    </AppDialog>
    {history && <AppCard><h2>Historique des affectations</h2><AppButton variant="secondary" onClick={() => setHistory(null)}>Fermer l’historique</AppButton>{!history.length && <p>Aucune révision.</p>}{history.map(h => <div key={h.version}><h3>Version {h.version} · {dateLabel(h.createdAt)}</h3><p>{h.reason}</p><p>Avant : {h.before.map(a => `${service(a.roleCode)} — ${name(a.participantId)}`).join(' ; ') || 'Aucune affectation'}</p><p>Après : {h.after.map(a => `${service(a.roleCode)} — ${name(a.participantId)}`).join(' ; ') || 'Aucune affectation'}</p></div>)}</AppCard>}
    {editable && <div className="liturgy-tools">
      <LiturgicalParticipants parishId={parishId} participants={participants} roles={roles} busy={busy} save={save} canReadChoirs={has(PERMISSIONS.CHOIR_READ)} />
      <AppCard><h2>Indisponibilités</h2><form onSubmit={e => { e.preventDefault(); save('/indisponibilites', 'POST', absence, () => setAbsence({ participantId: '', startsAt: '', endsAt: '' })); }}>
        <Field label="Intervenant"><select className="input" required value={absence.participantId} onChange={e => setAbsence({ ...absence, participantId: e.target.value })}><option value="">Choisir</option>{participants.map(p => <option key={p.id} value={p.id}>{p.name}</option>)}</select></Field>
        <Field label="Absent à partir de"><AppInput type="datetime-local" required value={absence.startsAt} onChange={e => setAbsence({ ...absence, startsAt: e.target.value })} /></Field>
        <Field label="Jusqu’au"><AppInput type="datetime-local" required min={absence.startsAt} value={absence.endsAt} onChange={e => setAbsence({ ...absence, endsAt: e.target.value })} /></Field><AppButton type="submit" disabled={busy}>Enregistrer l’indisponibilité</AppButton>
      </form><ul>{absences.map(a => <li key={a.id}>{name(a.participantId)} : {dateLabel(a.startsAt)} — {dateLabel(a.endsAt)} <AppButton disabled={busy} variant="secondary" onClick={() => save(`/indisponibilites/${a.id}`, 'DELETE')}>Retirer</AppButton></li>)}</ul></AppCard>
      <AppCard><h2>Services liturgiques</h2><p>Ajoutez un service selon les usages de votre paroisse.</p><form onSubmit={e => { e.preventDefault(); save('/roles', 'PUT', role, () => setRole({ code: `S_${crypto.randomUUID().replaceAll('-', '').toUpperCase()}`, label: '' })); }}>
        <Field label="Libellé"><AppInput required maxLength={100} value={role.label} onChange={e => setRole({ ...role, label: e.target.value })} /></Field><AppButton type="submit" disabled={busy}>Ajouter le service</AppButton>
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
