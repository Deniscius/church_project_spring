import React, { useId, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useTenant } from '../../../hooks/useTenant';
import { usePermissions } from '../../../hooks/usePermissions';
import { PERMISSIONS } from '../../../constants/roles';
import { collectionRequest } from '../../../services/collections.service';
import { liturgyRequest } from '../../../services/liturgy.service';
import AppButton from '../../../components/ui/AppButton';
import AppInput from '../../../components/ui/AppInput';
import AppDialog from '../../../components/ui/AppDialog';
import AppCard from '../../../components/ui/AppCard';
import PageHeader from '../../../components/ui/PageHeader';
import './collections.css';

const STATUS = { DRAFT: 'Brouillon', SUBMITTED: 'À valider', VALIDATED: 'Validé', CANCELLED: 'Annulé' };
const money = value => value == null ? 'À renseigner' : `${new Intl.NumberFormat('fr-FR').format(value)} F CFA`;
const monthLabel = value => new Date(`${value.slice(0, 7)}-01T12:00:00`).toLocaleDateString('fr-FR', { month: 'long', year: 'numeric' });
const dayLabel = value => new Date(`${value}T12:00:00`).toLocaleDateString('fr-FR');
function Field({ label, children }) { const id = useId(); return <div className="collection-field"><label htmlFor={id}>{label}</label>{React.cloneElement(children, { id })}</div>; }
const blankLine = () => ({ categoryCode: 'FIRST', amount: '', eventId: '', celebrationTime: '', place: '' });
function Editor({ initial, categories, save, close, busy, events, defaultDate }) {
  const [draft, setDraft] = useState(() => initial || { operationId: crypto.randomUUID(), collectedOn: defaultDate, title: '', declaredTotal: '', version: 0, lines: [blankLine()] });
  const change = (key, value) => setDraft(old => ({ ...old, [key]: value }));
  const updateLine = (index, key, value) => change('lines', draft.lines.map((l, i) => i === index ? { ...l, [key]: value } : l));
  const complete = draft.lines.length > 0 && draft.lines.every(l => l.amount !== '' && l.amount != null);
  const total = complete ? draft.lines.reduce((sum, l) => sum + Number(l.amount), 0) : null;
  const declared = draft.declaredTotal === '' || draft.declaredTotal == null ? null : Number(draft.declaredTotal);
  return <AppCard><h2>{initial ? 'Modifier le comptage' : 'Nouveau comptage'}</h2><p>Une case vide reste non renseignée. Saisissez zéro uniquement si le comptage a confirmé un montant nul.</p>
    <form onSubmit={e => { e.preventDefault(); save(initial ? `/${initial.id}` : '', initial ? 'PUT' : 'POST', { operationId: draft.operationId, collectedOn: draft.collectedOn, title: draft.title, declaredTotal: declared, version: draft.version, lines: draft.lines.map(l => ({ ...l, amount: l.amount === '' || l.amount == null ? null : Number(l.amount), eventId: l.eventId || null, celebrationTime: l.celebrationTime || null })) }, close); }}>
      <div className="collection-grid"><Field label="Date de recette"><AppInput type="date" required value={draft.collectedOn} onChange={e => change('collectedOn', e.target.value)} /></Field><Field label="Libellé du comptage"><AppInput required maxLength={150} value={draft.title} onChange={e => change('title', e.target.value)} /></Field></div>
      {draft.lines.map((line, index) => <fieldset className="collection-line" key={index}><legend>Ligne {index + 1}</legend><div className="collection-grid">
        <Field label={`Catégorie ${index + 1}`}><select className="input" required value={line.categoryCode} onChange={e => updateLine(index, 'categoryCode', e.target.value)}>{categories.map(c => <option value={c.code} key={c.code}>{c.label}</option>)}</select></Field>
        <Field label={`Montant ${index + 1} (F CFA)`}><AppInput type="number" min="0" max="1000000000000" step="1" value={line.amount ?? ''} onChange={e => updateLine(index, 'amount', e.target.value)} /></Field>
        <Field label={`Célébration ${index + 1} (facultative)`}><select className="input" value={line.eventId || ''} onChange={e => {
          const event = events.find(x => x.id === e.target.value);
          change('lines', draft.lines.map((l, i) => i === index ? { ...l, eventId: e.target.value, ...(event ? { celebrationTime: event.startsAt.slice(11, 16), place: event.place } : {}) } : l));
        }}><option value="">Saisie sans célébration liée</option>{events.filter(e => e.startsAt.slice(0, 10) === draft.collectedOn && e.status !== 'CANCELLED').map(e => <option key={e.id} value={e.id}>{e.startsAt.slice(11, 16)} · {e.title}</option>)}</select></Field>
        <Field label={`Heure ${index + 1} (facultative)`}><AppInput type="time" value={line.celebrationTime || ''} onChange={e => updateLine(index, 'celebrationTime', e.target.value)} /></Field>
        <Field label={`Lieu ${index + 1}`}><AppInput required maxLength={150} value={line.place} onChange={e => updateLine(index, 'place', e.target.value)} /></Field>
      </div><AppButton variant="secondary" onClick={() => change('lines', draft.lines.filter((_, i) => i !== index))}>Retirer la ligne {index + 1}</AppButton></fieldset>)}
      <div className="collection-actions"><AppButton variant="secondary" disabled={draft.lines.length >= 100} onClick={() => change('lines', [...draft.lines, blankLine()])}>Ajouter une ligne</AppButton></div>
      <Field label="Total du comptage physique (F CFA)"><AppInput type="number" min="0" max="1000000000000" step="1" value={draft.declaredTotal ?? ''} onChange={e => change('declaredTotal', e.target.value)} /></Field>
      <p><strong>Somme des lignes : {money(total)}</strong></p><p role="status">{total != null && declared != null ? total === declared ? 'Les totaux concordent.' : `Écart à expliquer : ${money(declared - total)}` : 'Le rapprochement nécessite toutes les lignes et le total physique.'}</p>
      <div className="collection-actions"><AppButton type="submit" disabled={busy}>Enregistrer le brouillon</AppButton><AppButton variant="secondary" onClick={close}>Fermer</AppButton></div>
    </form></AppCard>;
}
function Register({ parishId, month }) {
  const { has } = usePermissions();
  const write = has(PERMISSIONS.COLLECTION_WRITE), validate = has(PERMISSIONS.COLLECTION_VALIDATE), closeMonth = has(PERMISSIONS.COLLECTION_CLOSE);
  const [page, setPage] = useState(0), [editor, setEditor] = useState(undefined), [action, setAction] = useState(null);
  const [reason, setReason] = useState(''), [postedOn, setPostedOn] = useState(new Date().toLocaleDateString('en-CA', { timeZone: 'Africa/Lome' }));
  const [busy, setBusy] = useState(false), [error, setError] = useState(''), [notice, setNotice] = useState(''), [annual, setAnnual] = useState(false), [closing, setClosing] = useState(false);
  const first = `${month}-01`, last = `${month}-${new Date(Number(month.slice(0, 4)), Number(month.slice(5)), 0).getDate()}`;
  const [reportFrom, setReportFrom] = useState(`${month.slice(0, 4)}-01-01`);
  const [reportTo, setReportTo] = useState(`${month.slice(0, 4)}-12-31`);
  const from = annual ? reportFrom : first, to = annual ? reportTo : last;
  const listing = useQuery({ queryKey: ['collections', parishId, month, page], queryFn: () => collectionRequest(parishId, `?month=${first}&page=${page}&size=30`), refetchInterval: 30000 });
  const report = useQuery({ queryKey: ['collection-report', parishId, from, to], queryFn: () => collectionRequest(parishId, `/rapport?from=${from}&to=${to}`), refetchInterval: 30000 });
  const liturgy = useQuery({ queryKey: ['collection-events', parishId, month], queryFn: () => liturgyRequest(parishId, `?from=${first}&to=${last}`), enabled: has(PERMISSIONS.SCHEDULE_READ), retry: false });
  async function refresh() { await Promise.all([listing.refetch(), report.refetch()]); }
  async function save(path, method, body, done) {
    if (busy) return; setBusy(true); setError(''); setNotice('');
    try { await collectionRequest(parishId, path, method, body); done?.(); await refresh(); setNotice('Opération enregistrée.'); }
    catch (e) { setError(e.message || 'Impossible d’enregistrer cette opération.'); }
    finally { setBusy(false); }
  }
  async function download() {
    setError('');
    try { const blob = await collectionRequest(parishId, `/rapport.csv?from=${from}&to=${to}`, 'GET', undefined, 'blob'); const url = URL.createObjectURL(blob); const a = document.createElement('a'); a.href = url; a.download = `quetes-${from}-${to}.csv`; a.click(); setTimeout(() => URL.revokeObjectURL(url), 1000); }
    catch (e) { setError(e.message); }
  }
  if (listing.isPending) return <p role="status">Chargement des quêtes…</p>;
  if (listing.error) return <div role="alert"><p>{listing.error.message}</p><AppButton onClick={() => listing.refetch()}>Réessayer</AppButton></div>;
  const { entries, total, categories, closed } = listing.data;
  return <>
    <div className="collection-summary"><span>Mois {closed ? 'clôturé' : 'ouvert'}</span><strong>{total} comptage{total > 1 ? 's' : ''}</strong><strong>Total validé du rapport : {report.data ? money(report.data.total) : 'Chargement…'}</strong></div>
    <p>Ces recettes en espèces sont distinctes des paiements en ligne.</p>
    <div className="collection-actions"><AppButton variant="secondary" onClick={refresh}>Actualiser</AppButton>{write && !closed && <AppButton onClick={() => { setEditor(null); setError(''); }}>Nouveau comptage</AppButton>}{closeMonth && !closed && <AppButton variant="secondary" disabled={busy} onClick={() => setClosing(true)}>Clôturer le mois</AppButton>}</div>
    <AppDialog open={closing} title="Clôturer le mois" confirmLabel="Clôturer définitivement" danger busy={busy} onCancel={() => setClosing(false)}
      onConfirm={async () => { await save(`/cloture?month=${first}`, 'POST'); setClosing(false); }}>
      <p style={{ margin: 0 }}>Clôturer {monthLabel(month)} ? Tous les comptages doivent être validés ou annulés. Cette action est définitive : plus aucune saisie ne sera possible sur ce mois.</p>
    </AppDialog>
    {error && <p className="collection-error" role="alert">{error}</p>}{notice && <p role="status">{notice}</p>}
    {editor !== undefined && <Editor key={editor?.id || 'new'} initial={editor} categories={categories} busy={busy} save={save} close={() => setEditor(undefined)} events={liturgy.data?.events || []} defaultDate={month === postedOn.slice(0, 7) ? postedOn : first} />}
    {action && <AppCard><h2>{action.type === 'contre-ecriture' ? 'Préparer une contre-écriture' : 'Confirmer le contrôle du comptage'}</h2><p>{action.entry.title} · {money(action.entry.computedTotal)}</p><form onSubmit={e => { e.preventDefault(); save(`/${action.entry.id}/${action.type}`, 'POST', action.type === 'contre-ecriture' ? { operationId: action.operationId, postedOn, reason } : { version: action.entry.version, reason }, () => { setAction(null); setReason(''); }); }}>
      {action.type === 'contre-ecriture' && <><p>Les lignes opposées seront soumises à une autre personne. Saisissez ensuite le comptage correct séparément.</p><Field label="Date de comptabilisation"><AppInput type="date" required value={postedOn} onChange={e => setPostedOn(e.target.value)} /></Field></>}
      <Field label="Motif du contrôle ou de la correction"><AppInput required maxLength={250} value={reason} onChange={e => setReason(e.target.value)} /></Field><div className="collection-actions"><AppButton type="submit" disabled={busy}>Confirmer</AppButton><AppButton variant="secondary" onClick={() => setAction(null)}>Fermer</AppButton></div>
    </form></AppCard>}
    <div className="collection-entries">{entries.length === 0 && <AppCard><h2>Aucun comptage ce mois-ci</h2><p>Commencez par saisir le premier comptage du mois.</p></AppCard>}{entries.map(entry => <AppCard key={entry.id}>
      <div className="collection-heading"><div><span className={`collection-state collection-state-${entry.status.toLowerCase()}`}>{STATUS[entry.status]}</span><h2>{entry.title}</h2><p>{new Date(`${entry.collectedOn}T12:00:00`).toLocaleDateString('fr-FR')}{entry.reversalOf ? ' · Contre-écriture' : ''}</p></div><strong>{money(entry.computedTotal)}</strong></div>
      <ul>{entry.lines.map((line, i) => <li key={i}>{categories.find(c => c.code === line.categoryCode)?.label || line.categoryCode} · {line.celebrationTime?.slice(0, 5) || 'Sans horaire'} · {line.place} : <strong>{money(line.amount)}</strong></li>)}</ul>
      <p>Total physique : {money(entry.declaredTotal)}{entry.complete && entry.declaredTotal != null ? ` · Écart : ${money(entry.declaredTotal - entry.computedTotal)}` : ' · Comptage incomplet'}</p>
      {entry.reason && <p>Dernier motif : {entry.reason}</p>}
      <div className="collection-actions">{write && !closed && entry.status === 'DRAFT' && !entry.reversalOf && <AppButton disabled={busy} onClick={() => setEditor(entry)}>Modifier</AppButton>}
        {[...(write && !closed && entry.status === 'DRAFT' ? ['soumettre'] : []), ...(validate && !closed && entry.status === 'SUBMITTED' ? entry.reversalOf ? ['valider'] : ['valider', 'retour'] : []), ...(write && !closed && ['DRAFT', 'SUBMITTED'].includes(entry.status) ? ['annuler'] : []), ...(write && entry.status === 'VALIDATED' && !entry.reversalOf ? ['contre-ecriture'] : [])].map(type => <AppButton key={type} variant="secondary" disabled={busy} onClick={() => { setAction({ entry, type, operationId: crypto.randomUUID() }); setReason(''); }}>{({ soumettre: 'Soumettre au contrôle', valider: 'Valider', retour: 'Renvoyer en brouillon', annuler: 'Annuler', 'contre-ecriture': 'Contre-écriture' })[type]}</AppButton>)}
      </div>
    </AppCard>)}</div>
    {(total > 30 || page > 0) && <div className="collection-actions"><AppButton variant="secondary" disabled={page === 0} onClick={() => setPage(page - 1)}>Précédent</AppButton><span>Page {page + 1}</span><AppButton variant="secondary" disabled={(page + 1) * 30 >= total} onClick={() => setPage(page + 1)}>Suivant</AppButton></div>}
    <AppCard><h2>Rapport des recettes validées</h2><label><input type="checkbox" checked={annual} onChange={e => setAnnual(e.target.checked)} /> Rapport annuel ou période personnalisée</label>{annual && <div className="collection-grid"><Field label="Début du rapport"><AppInput type="date" required value={reportFrom} onChange={e => { if (e.target.value) setReportFrom(e.target.value); }} /></Field><Field label="Fin du rapport"><AppInput type="date" required min={reportFrom} value={reportTo} onChange={e => { if (e.target.value) setReportTo(e.target.value); }} /></Field></div>}<p>Du {dayLabel(from)} au {dayLabel(to)}, comptages validés uniquement.</p>
      {report.error && <p role="alert">{report.error.message}</p>}{report.data && <><p>En attente sur cette période : {report.data.draftCount} en brouillon, {report.data.submittedCount} à valider.</p><div className="collection-report"><table><thead><tr><th>Mois</th><th>Catégorie</th><th>Heure</th><th>Lieu</th><th>Montant validé</th></tr></thead><tbody>{report.data.rows.map((r, i) => <tr key={i}><td>{/^\d{4}-\d{2}/.test(r.month) ? monthLabel(r.month) : r.month}</td><td>{r.category}</td><td>{r.celebrationTime?.slice(0, 5) || '—'}</td><td>{r.place}</td><td>{money(r.total)}</td></tr>)}</tbody></table></div><p><strong>Total : {money(report.data.total)}</strong></p></>}
      <AppButton variant="secondary" onClick={download}>Exporter le rapport (Excel)</AppButton>
    </AppCard>
    {write && <CategoryForm busy={busy} save={save} />}
  </>;
}
function CategoryForm({ busy, save }) {
  const [label, setLabel] = useState('');
  const [code, setCode] = useState(() => `C_${crypto.randomUUID().replaceAll('-', '').toUpperCase()}`);
  return <AppCard><h2>Ajouter une catégorie de recette</h2><form onSubmit={e => { e.preventDefault(); save('/categories', 'PUT', { code, label }, () => { setLabel(''); setCode(`C_${crypto.randomUUID().replaceAll('-', '').toUpperCase()}`); }); }}><Field label="Nom de la catégorie"><AppInput required maxLength={100} value={label} onChange={e => setLabel(e.target.value)} /></Field><AppButton type="submit" disabled={busy}>Ajouter la catégorie</AppButton></form></AppCard>;
}
export default function CollectionsPage() {
  const { activeParish } = useTenant();
  const [month, setMonth] = useState(() => new Date().toLocaleDateString('en-CA', { timeZone: 'Africa/Lome' }).slice(0, 7));
  return <div className="collections-page"><PageHeader title="Quêtes et recettes" subtitle="Compter, rapprocher et valider les recettes de la paroisse." /><Field label="Mois du registre"><AppInput type="month" required value={month} onChange={e => { if (e.target.value) setMonth(e.target.value); }} /></Field>{activeParish?.id ? <Register key={`${activeParish.id}-${month}`} parishId={activeParish.id} month={month} /> : <p>Sélectionnez une paroisse.</p>}</div>;
}
