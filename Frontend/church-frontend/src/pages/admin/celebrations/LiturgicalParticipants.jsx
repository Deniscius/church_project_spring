import React, { useId, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { choirService } from '../../../services/choir.service';
import AppButton from '../../../components/ui/AppButton';
import AppInput from '../../../components/ui/AppInput';
import AppCard from '../../../components/ui/AppCard';

const KINDS = { PRIEST: 'Prêtre', PERSON: 'Personne', GROUP: 'Groupe' };
const defaults = kind => kind === 'PRIEST' ? ['CELEBRANT', 'CONCELEBRANT'] : kind === 'PERSON' ? ['FIRST_READING', 'PSALM', 'SECOND_READING'] : ['CHOIR', 'ASSOCIATION', 'FIDEI_CUSTOS', 'SERVERS'];
function Field({ label, children }) { const id = useId(); return <div className="liturgy-field"><label htmlFor={id}>{label}</label>{React.cloneElement(children, { id })}</div>; }
function Editor({ initial, roles, choirs, busy, save, done }) {
  const [draft, setDraft] = useState(() => initial ? { name: initial.name, kind: initial.kind, choirId: initial.choirId, serviceCodes: initial.serviceCodes } : { name: '', kind: 'PERSON', choirId: null, serviceCodes: defaults('PERSON') });
  return <form onSubmit={e => { e.preventDefault(); save(initial ? `/intervenants/${initial.id}` : '/intervenants', initial ? 'PUT' : 'POST', initial ? { participant: draft, version: initial.version } : draft, done); }}>
    <Field label="Catégorie de l’intervenant"><select className="input" disabled={Boolean(initial?.choirId)} value={draft.kind} onChange={e => setDraft({ ...draft, kind: e.target.value, choirId: null, serviceCodes: defaults(e.target.value) })}>{Object.entries(KINDS).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></Field>
    {draft.kind === 'GROUP' && !initial && <Field label="Chorale existante (facultatif)"><select className="input" value={draft.choirId || ''} onChange={e => { const c = choirs.find(c => c.publicId === e.target.value); setDraft({ ...draft, choirId: c?.publicId || null, name: c?.nom || draft.name, serviceCodes: c ? ['CHOIR'] : defaults('GROUP') }); }}><option value="">Autre groupe paroissial</option>{choirs.filter(c => c.isActive !== false).map(c => <option key={c.publicId} value={c.publicId}>{c.nom}</option>)}</select></Field>}
    <Field label="Nom de l’intervenant ou du groupe"><AppInput required maxLength={150} readOnly={Boolean(draft.choirId)} value={draft.name} onChange={e => setDraft({ ...draft, name: e.target.value })} /></Field>
    {draft.choirId && <p>Le nom de cette chorale est géré dans la rubrique Chorales.</p>}
    <fieldset className="liturgy-services"><legend>Services que cet intervenant peut assurer</legend>{roles.filter(r => draft.kind === 'PRIEST' || !['CELEBRANT', 'CONCELEBRANT'].includes(r.code)).map(r => <label key={r.code}><input type="checkbox" checked={draft.serviceCodes.includes(r.code)} onChange={e => setDraft({ ...draft, serviceCodes: e.target.checked ? [...draft.serviceCodes, r.code] : draft.serviceCodes.filter(c => c !== r.code) })} /> {r.label}</label>)}</fieldset>
    <div className="liturgy-actions"><AppButton type="submit" disabled={busy || draft.serviceCodes.length === 0}>{initial ? 'Enregistrer l’intervenant' : 'Ajouter l’intervenant'}</AppButton>{initial && <AppButton variant="secondary" onClick={done}>Fermer la fiche</AppButton>}</div>
  </form>;
}
export default function LiturgicalParticipants({ parishId, participants, roles, busy, save, canReadChoirs }) {
  const [selected, setSelected] = useState(null), [archived, setArchived] = useState(false), [query, setQuery] = useState('');
  const [generation, setGeneration] = useState(0);
  const done = () => { setSelected(null); setGeneration(old => old + 1); };
  const choirs = useQuery({ queryKey: ['liturgy-available-choirs', parishId], queryFn: () => choirService.list(parishId), enabled: canReadChoirs });
  const displayed = participants.filter(p => (archived || p.active) && p.name.toLocaleLowerCase('fr').includes(query.toLocaleLowerCase('fr')));
  return <AppCard><h2>Intervenants liturgiques</h2><p>Les personnes n’ont pas besoin d’un compte de connexion. Choisissez leurs services avant de les affecter à une équipe.</p>
    {choirs.error && <p role="alert">La liste des chorales ne peut pas être chargée pour le moment.</p>}
    <Editor key={selected?.id || `new-${generation}`} initial={selected} roles={roles} choirs={choirs.data || []} busy={busy} save={save} done={done} />
    <Field label="Rechercher un intervenant"><AppInput type="search" value={query} onChange={e => setQuery(e.target.value)} /></Field><label><input type="checkbox" checked={archived} onChange={e => setArchived(e.target.checked)} /> Afficher aussi les intervenants archivés ou les chorales désactivées</label>
    <ul className="liturgy-participants">{displayed.map(p => <li key={p.id}><strong>{p.name}</strong> · {KINDS[p.kind]} {!p.active && '· Inactif'}<p>{p.serviceCodes.map(code => roles.find(r => r.code === code)?.label || code).join(' · ')}</p><div className="liturgy-actions"><AppButton variant="secondary" disabled={busy} onClick={() => setSelected(p)}>Modifier {p.name}</AppButton><AppButton variant="secondary" disabled={busy} onClick={() => save(`/intervenants/${p.id}/activation`, 'PUT', { active: !p.active, version: p.version })}>{p.active ? 'Archiver' : 'Réactiver'}</AppButton></div></li>)}</ul>
  </AppCard>;
}
