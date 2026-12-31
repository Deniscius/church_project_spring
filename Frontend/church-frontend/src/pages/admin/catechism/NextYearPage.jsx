import React, { useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import '../../../components/catechism/catechism.css';
import AppButton from '../../../components/ui/AppButton';
import CheckLine from '../../../components/ui/CheckLine';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { useCatechism, useCatechismSave } from '../../../hooks/queries/useCatechism';
import { useTenant } from '../../../hooks/useTenant';
import { absenceText, fullName, yearName } from '../../../utils/catechism';
import { plural } from '../../../utils/programs';

/** Tout le monde passe, sauf ceux que l’on décoche. */
export default function NextYearPage() {
  const { activeParish } = useTenant();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const [repeats, setRepeats] = useState([]);
  const parishId = activeParish?.id;
  const year = params.get('annee');
  const { data, error, isLoading, refetch } = useCatechism(parishId, `/annee-suivante${/^\d{4}$/.test(year || '') ? `?annee=${year}` : ''}`);
  const save = useCatechismSave(parishId);
  const people = data ? data.groups.reduce((total, group) => total + group.people.length, 0) : 0;
  const submit = () => save.mutate(['/annee-suivante', 'POST', { from: data.from, repeats }], { onSuccess: () => navigate(`/admin/catechese?annee=${data.to}`) });
  return (
    <div className="stack">
      <PageHeader title={data ? `Préparer ${yearName(data.to)}` : 'Préparer l’année suivante'} subtitle="Tout le monde passe. Décochez ceux qui refont leur année." backTo="/admin/catechese" backLabel="Catéchèse" />
      {error ? <LoadError onRetry={refetch}>{error.message}</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data?.moved ? <p role="status">{plural(data.moved, 'personne est déjà passée', 'personnes sont déjà passées')} dans la nouvelle année.</p> : null}
      {data && !people ? <p className="muted" role="status">Il ne reste personne à faire passer.</p> : null}
      {data?.groups.filter((group) => group.people.length).map((group) => (
        <section key={group.id} className="pass-list">
          <h2>{group.name}</h2>
          <p className="muted">{group.next ? `Ensuite : ${group.next}` : 'Parcours terminé à la fin de l’année'}</p>
          {group.people.map((person) => <CheckLine key={person.id} label={fullName(person)} hint={repeats.includes(person.id) ? 'Refait son année' : absenceText(person) || null} checked={!repeats.includes(person.id)} onChange={(passes) => setRepeats(passes ? repeats.filter((id) => id !== person.id) : [...repeats, person.id])} />)}
        </section>
      ))}
      {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      {people ? (
        <>
          <p>Les groupes gardent leur jour, leur lieu et leurs catéchistes ; vous pourrez les changer. L’année en cours continue normalement.</p>
          <div className="button-row"><AppButton loading={save.isPending} onClick={submit}>{repeats.length ? `Faire passer ${plural(people - repeats.length, 'personne')}, ${repeats.length > 1 ? `${repeats.length} refont` : '1 refait'} l’année` : `Faire passer ${people > 1 ? `les ${people} personnes` : 'cette personne'}`}</AppButton></div>
        </>
      ) : null}
    </div>
  );
}
