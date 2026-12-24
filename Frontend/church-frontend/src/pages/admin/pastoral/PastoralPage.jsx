import React, { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useTenant } from '../../../hooks/useTenant';
import { usePermissions } from '../../../hooks/usePermissions';
import { PERMISSIONS } from '../../../constants/roles';
import { pastoralRequest } from '../../../services/pastoral.service';
import AppButton from '../../../components/ui/AppButton';
import AppInput from '../../../components/ui/AppInput';
import AppDialog from '../../../components/ui/AppDialog';
import AppCard from '../../../components/ui/AppCard';
import PageHeader from '../../../components/ui/PageHeader';
import './pastoral.css';

const STRUCTURES = { CPP: 'CPP', CPAE: 'CPAE', COMMISSION: 'Commission', ASSOCIATION: 'Association', CHOIR: 'Chorale', MOVEMENT: 'Mouvement', FEDERATION: 'Fédération', OTHER: 'Autre structure' };
const FREQUENCIES = { ONCE: 'Une seule fois', WEEKLY: 'Chaque semaine', MONTHLY_DATE: 'Même jour du mois', FIRST_WEEKDAY: 'Premier jour choisi du mois', LAST_WEEKDAY: 'Dernier jour choisi du mois' };
const DAYS = { MONDAY: 'Lundi', TUESDAY: 'Mardi', WEDNESDAY: 'Mercredi', THURSDAY: 'Jeudi', FRIDAY: 'Vendredi', SATURDAY: 'Samedi', SUNDAY: 'Dimanche' };
const STATES = { DRAFT: 'Brouillon', CONFIRMED: 'Confirmé', CANCELLED: 'Annulé' };
const day = value => value ? new Date(`${value.slice(0, 10)}T12:00:00`).toLocaleDateString('fr-FR') : null;
const TABS = { ACTIVITY: ['activities', 'Activités'], PERSON: ['people', 'Personnes'], STRUCTURE: ['structures', 'Structures'], MANDATE: ['mandates', 'Mandats'], YEAR: ['years', 'Années pastorales'] };
function Field({ label, children }) { const id = React.useId(); return <div className="pastoral-field"><label htmlFor={id}>{label}</label>{React.cloneElement(children, { id })}</div>; }
function Choices({ values }) { return Object.entries(values).map(([value, label]) => <option key={value} value={value}>{label}</option>); }
function blank(kind) {
  return ({ STRUCTURE: { name: '', kind: 'CPP', choirId: null, active: true }, PERSON: { name: '', kind: 'PERSON', email: null, phone: null, updateContacts: true }, MANDATE: { participantId: '', structureId: '', responsibility: '', startsOn: '', endsOn: null }, YEAR: { name: '', startsOn: '', endsOn: '', zone: 'Africa/Lome' }, ACTIVITY: { title: '', yearId: '', structureId: null, startsOn: null, endsOn: null, time: null, durationMinutes: 60, frequency: 'ONCE', weekday: null, afterCelebrationId: null, place: '', state: 'DRAFT' } })[kind];
}
function Editor({ kind, initial, data, close, save, busy, imported }) {
  const [values, setValues] = useState(() => initial?.values || blank(kind));
  const [operationId] = useState(() => crypto.randomUUID());
  const [confirmDuplicate, setConfirmDuplicate] = useState(false);
  const [entityId] = useState(() => initial?.id || crypto.randomUUID());
  const change = (key, value) => setValues(old => ({ ...old, [key]: value }));
  function text(key, label, type = 'text', required = false, maxLength = 150) { return <Field label={label}><AppInput type={type} required={required} maxLength={maxLength} value={values[key] ?? ''} onChange={e => change(key, e.target.value || (required ? '' : null))} /></Field>; }
  function select(key, label, options, required = true) { return <Field label={label}><select className="input" required={required} value={values[key] ?? ''} disabled={key === 'kind' && kind === 'PERSON' && Boolean(initial?.id)} onChange={e => change(key, e.target.value || null)}><option value="">Choisir</option><Choices values={options} /></select></Field>; }
  const refs = field => Object.fromEntries(data[field].map(r => [r.id, field === 'years' ? `${r.values.name} · ${r.values.zone}` : r.values.name || r.values.title]));
  const duplicate = ['PERSON', 'STRUCTURE'].includes(kind) && data[TABS[kind][0]].some(r => r.id !== initial?.id && r.values.name.trim().toLocaleLowerCase('fr') === values.name?.trim().toLocaleLowerCase('fr'));
  const submit = () => save({ operationId, entityId, kind, version: initial?.version ?? 0, values }, close, imported);
  return <AppCard><h2>{imported ? 'Vérifier la fiche issue du document' : initial?.id ? 'Modifier la fiche' : 'Nouvelle fiche'}</h2>
    {imported && <p>Le texte extrait est une proposition. Complétez les références et les dates ; aucune publication n’est automatique.</p>}
    <form onSubmit={e => { e.preventDefault(); if (duplicate) setConfirmDuplicate(true); else submit(); }}>
      <div className="pastoral-grid">
        {kind === 'STRUCTURE' && <>{text('name', 'Nom de la structure', 'text', true)}{select('kind', 'Type de structure', STRUCTURES)}{values.kind === 'CHOIR' && select('choirId', 'Chorale existante (facultative)', Object.fromEntries(data.choirs.map(c => [c.id, c.name])), false)}<Field label="Structure active"><input type="checkbox" checked={values.active} onChange={e => change('active', e.target.checked)} /></Field><p>Une chorale existante doit être rattachée par son identifiant, sans fusion par nom. Le registre Chorales conserve son nom officiel.</p></>}
        {kind === 'PERSON' && <>{text('name', 'Nom complet', 'text', true)}{select('kind', 'Type de personne ou de groupe', { PERSON: 'Personne', PRIEST: 'Prêtre', GROUP: 'Groupe' })}{data.contactsVisible && <>{text('email', 'E-mail privé', 'email', false, 200)}{text('phone', 'Téléphone privé', 'tel', false, 40)}</>}<p>Les responsabilités pastorales n’accordent aucun accès informatique ni service liturgique automatiquement.</p></>}
        {kind === 'MANDATE' && <>{select('participantId', 'Personne ou groupe', refs('people'))}{select('structureId', 'Structure', refs('structures'))}{text('responsibility', 'Responsabilité', 'text', true)}{text('startsOn', 'Début du mandat', 'date', true)}{text('endsOn', 'Fin du mandat (facultative)', 'date')}</>}
        {kind === 'YEAR' && <>{text('name', 'Nom de l’année pastorale', 'text', true)}{text('startsOn', 'Début de l’année', 'date', true)}{text('endsOn', 'Fin de l’année', 'date', true)}{text('zone', 'Fuseau horaire', 'text', true, 60)}</>}
        {kind === 'ACTIVITY' && <>{text('title', 'Titre', 'text', true)}{select('yearId', 'Année pastorale', refs('years'))}{select('structureId', 'Structure organisatrice (facultative)', refs('structures'), false)}{text('place', 'Lieu', 'text', true)}{text('startsOn', 'Date de début (laisser vide si à fixer)', 'date')}{text('endsOn', 'Fin de période ou de récurrence', 'date')}{select('frequency', 'Récurrence', FREQUENCIES)}{['WEEKLY', 'FIRST_WEEKDAY', 'LAST_WEEKDAY'].includes(values.frequency) && select('weekday', 'Jour de la semaine', DAYS)}{select('afterCelebrationId', 'Après une messe (facultatif, choisir la même date sans heure fixe)', Object.fromEntries(data.celebrations.map(c => [c.id, `${c.startsAt} · ${c.title}`])), false)}{text('time', 'Heure locale (facultative)', 'time')}<Field label="Durée prévue en minutes"><AppInput type="number" min="1" max="10080" required value={values.durationMinutes} onChange={e => change('durationMinutes', Number(e.target.value))} /></Field><p>Une date inconnue reste à planifier. La confirmation se fait séparément en ligne.</p></>}
      </div>
      {duplicate && <p role="status" className="pastoral-warning">Un nom identique existe déjà. Comparez les fiches avant de créer un doublon.</p>}
      <div className="pastoral-actions"><AppButton type="submit" disabled={busy}>Enregistrer {kind === 'ACTIVITY' ? 'le brouillon' : 'la fiche'}</AppButton><AppButton variant="secondary" onClick={close}>Fermer</AppButton></div>
    </form>
    <AppDialog open={confirmDuplicate} title="Ce nom existe déjà" confirmLabel="Enregistrer quand même" cancelLabel="Vérifier" onCancel={() => setConfirmDuplicate(false)} onConfirm={() => { setConfirmDuplicate(false); submit(); }}>
      <p style={{ margin: 0 }}>Une autre fiche s’appelle « {values.name} ». Enregistrez seulement s’il s’agit bien d’une autre personne ou structure.</p>
    </AppDialog>
  </AppCard>;
}
function WordPreview({ parishId, onTextSelected }) {
  const [rows, setRows] = useState([]), [error, setError] = useState(''), [busy, setBusy] = useState(false);
  async function preview(file) {
    if (!file) return; setError(''); setRows([]);
    if (!file.name.toLowerCase().endsWith('.docx') || file.size > 2000000) { setError('Choisissez un DOCX de 2 Mo maximum.'); return; }
    setBusy(true);
    try { const body = new FormData(); body.append('file', file); setRows(await pastoralRequest(parishId, '/import/apercu', 'POST', body)); }
    catch (e) { setError(e.message); } finally { setBusy(false); }
  }
  return <AppCard><h2>Reprendre un document Word</h2><p>Le fichier reste inchangé. Choisissez un texte, puis complétez et vérifiez la fiche dans l’onglet actif. Les en-têtes, montants et consignes ne deviennent pas automatiquement des données.</p><Field label="Document à examiner"><input type="file" accept=".docx" disabled={busy} onChange={e => preview(e.target.files?.[0])} /></Field>{busy && <p role="status">Lecture du document…</p>}{error && <p role="alert">{error}</p>}<div className="pastoral-import">{rows.map(row => <div key={`${row.table}-${row.line}`}><strong>Tableau {row.table} · ligne {row.line}</strong><div className="pastoral-actions">{row.cells.filter(Boolean).map((cell, i) => <button key={i} className="pastoral-cell" onClick={() => onTextSelected(cell)}>{cell}</button>)}</div></div>)}</div></AppCard>;
}
function Workspace({ parishId, month }) {
  const { has } = usePermissions();const manage = has(PERMISSIONS.PASTORAL_MANAGE), publish = has(PERMISSIONS.PASTORAL_PUBLISH);
  const [kind, setKind] = useState('ACTIVITY'), [editor, setEditor] = useState(null), [busy, setBusy] = useState(false), [error, setError] = useState(''), [notice, setNotice] = useState(''), [search, setSearch] = useState(''), [showImport, setShowImport] = useState(false);
  const first = `${month}-01`, last = `${month}-${new Date(Number(month.slice(0, 4)), Number(month.slice(5)), 0).getDate()}`;
  const query = useQuery({ queryKey: ['pastoral', parishId, month], queryFn: () => pastoralRequest(parishId, `?from=${first}&to=${last}`), refetchInterval: 30000 });
  async function save(command, done, imported) { setBusy(true); setError(''); setNotice(''); try { await pastoralRequest(parishId, imported ? '/import/confirmer' : '/operations', 'POST', imported ? [command] : command); done(); await query.refetch(); setNotice('Fiche enregistrée.'); } catch (e) { setError(e.message || 'Enregistrement impossible. Votre saisie est conservée.'); } finally { setBusy(false); } }
  async function transition(row, state) { setBusy(true); setError(''); try { await pastoralRequest(parishId, `/activites/${row.id}/statut`, 'PUT', { version: row.version, state }); await query.refetch(); } catch (e) { setError(e.message); } finally { setBusy(false); } }
  if (query.isPending) return <p role="status">Chargement de la vie pastorale…</p>;
  if (query.error) return <AppCard><p role="alert">{query.error.message}</p><AppButton onClick={() => query.refetch()}>Réessayer</AppButton></AppCard>;
  const data = query.data, rows = data[TABS[kind][0]], name = (items, id) => items.find(r => r.id === id)?.values.name || '—';
  function exportCsv() {
    const cell = v => `"${String(v ?? '').replace(/^[\s]*[=+@-]/, "'$&").replaceAll('"', '""')}"`;
    const csv = [['Type', 'Identifiant', 'Nom ou responsabilité', 'Début', 'Fin', 'État'], ...rows.map(r => [TABS[kind][1], r.id, r.values.name || r.values.title || r.values.responsibility, r.values.startsOn, r.values.endsOn, STATES[r.values.state] || ''])].map(row => row.map(cell).join(';')).join('\r\n');
    const url = URL.createObjectURL(new Blob(['\uFEFF', csv], { type: 'text/csv;charset=utf-8' })); const a = document.createElement('a'); a.href = url; a.download = `pastorale-${kind.toLowerCase()}-${month}.csv`; a.click(); setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  return <>
    <div className="pastoral-tabs" role="group" aria-label="Rubriques pastorales">{Object.entries(TABS).map(([key, [field, label]]) => <button key={key} aria-pressed={kind === key} onClick={() => { setKind(key); setEditor(null); setSearch(''); }}>{label}<span>{data[field].length}</span></button>)}</div>
    <div className="pastoral-actions"><Field label="Rechercher dans la rubrique"><AppInput type="search" value={search} onChange={e => setSearch(e.target.value)} /></Field>{manage && <AppButton onClick={() => setEditor({ kind, initial: null })}>Ajouter</AppButton>}<AppButton variant="secondary" onClick={exportCsv}>Exporter (Excel, sans coordonnées)</AppButton>{manage && <AppButton variant="secondary" onClick={() => setShowImport(v => !v)}>Reprendre un document Word</AppButton>}</div>
    {error && <p role="alert" className="pastoral-warning">{error}</p>}{notice && <p role="status">{notice}</p>}
    {showImport && <WordPreview parishId={parishId} onTextSelected={value => { if (!['PERSON', 'STRUCTURE', 'ACTIVITY'].includes(kind)) { setError('Choisissez Personnes, Structures ou Activités pour préparer cette reprise.'); return; } const values = { ...blank(kind), [kind === 'ACTIVITY' ? 'title' : 'name']: value }; setEditor({ kind, initial: { values }, imported: true, key: crypto.randomUUID() }); }} />}
    {editor && <Editor key={editor.key || editor.initial?.id || `${editor.kind}-new`} kind={editor.kind} initial={editor.initial} imported={editor.imported} data={data} save={save} busy={busy} close={() => setEditor(null)} />}
    {kind === 'ACTIVITY' && <AppCard><h2>Agenda du mois</h2><div className="pastoral-agenda">{data.occurrences.length ? data.occurrences.map((o, i) => <div key={`${o.activityId}-${i}`}><time dateTime={o.date}>{day(o.date)}</time><strong>{o.title}</strong><span>{o.startsAt?.slice(11, 16) || 'Heure à préciser'}{o.endsAt && o.endsAt.slice(0, 10) !== o.date ? ` — ${day(o.endsAt)}` : ''} · {o.place}</span><small>{o.timing} · {STATES[o.state]}</small></div>) : <p>Rien de prévu ce mois-ci.</p>}</div></AppCard>}
    <div className="pastoral-cards">{rows.filter(r => JSON.stringify(r.values).toLocaleLowerCase('fr').includes(search.toLocaleLowerCase('fr'))).map(row => { const v = row.values; return <AppCard key={row.id}><h2>{v.name || v.title || v.responsibility}</h2>
      {kind === 'STRUCTURE' && <p>{STRUCTURES[v.kind]} · {v.active ? 'Active' : 'Archivée'}</p>}
      {kind === 'PERSON' && <><p>{({ PRIEST: 'Prêtre', PERSON: 'Personne', GROUP: 'Groupe' })[v.kind]}</p>{data.contactsVisible && <p>{v.email || 'E-mail non renseigné'}<br />{v.phone || 'Téléphone non renseigné'}</p>}</>}
      {kind === 'MANDATE' && <p>{name(data.people, v.participantId)} · {name(data.structures, v.structureId)}<br />{v.endsOn ? `Du ${day(v.startsOn)} au ${day(v.endsOn)}` : `Depuis le ${day(v.startsOn)}`}</p>}
      {kind === 'YEAR' && <p>Du {day(v.startsOn)} au {day(v.endsOn)}</p>}
      {kind === 'ACTIVITY' && <p>{STATES[v.state]} · {day(v.startsOn) || 'Date à fixer'}{v.endsOn ? ` — ${day(v.endsOn)}` : ''}<br />{FREQUENCIES[v.frequency]} · {v.place}</p>}
      <div className="pastoral-actions">{manage && (kind !== 'ACTIVITY' || v.state === 'DRAFT') && <AppButton variant="secondary" disabled={busy} onClick={() => setEditor({ kind, initial: row })}>Modifier</AppButton>}{publish && kind === 'ACTIVITY' && Object.keys(STATES).filter(s => s !== v.state).map(s => <AppButton key={s} variant="secondary" disabled={busy || (s === 'CONFIRMED' && !v.startsOn)} onClick={() => transition(row, s)}>{({ DRAFT: 'Repasser en brouillon', CONFIRMED: 'Confirmer en ligne', CANCELLED: 'Annuler' })[s]}</AppButton>)}</div>
    </AppCard>; })}</div>
    {!rows.length && <AppCard><h2>{TABS[kind][1]} : rien pour l’instant</h2><p>Ajoutez une première fiche, ou reprenez un document Word existant.</p></AppCard>}
  </>;
}
export default function PastoralPage() {
  const { activeParish } = useTenant();const [month, setMonth] = useState(() => new Date().toLocaleDateString('en-CA', { timeZone: 'Africa/Lome' }).slice(0, 7));
  return <div className="pastoral-page"><PageHeader title="Vie pastorale" subtitle="Les personnes, les équipes et les rendez-vous de votre paroisse." /><Field label="Mois de l’agenda"><AppInput type="month" required value={month} onChange={e => { if (e.target.value) setMonth(e.target.value); }} /></Field>{activeParish?.id ? <Workspace key={`${activeParish.id}-${month}`} parishId={activeParish.id} month={month} /> : <p>Sélectionnez une paroisse.</p>}</div>;
}
