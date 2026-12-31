import React, { useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import AppButton from '../../../components/ui/AppButton';
import AppSelect from '../../../components/ui/AppSelect';
import ChoiceList from '../../../components/ui/ChoiceList';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { ROUTES, routePath } from '../../../constants/routes';
import { useAffectations, useParishes, usePlatformSave } from '../../../hooks/queries/usePlatform';
import { userService } from '../../../services/user.service';
import { PARISH_JOBS, parishJobs, personName } from '../../../utils/teamRoles';

function NominationForm({ person, current, parishes }) {
  const navigate = useNavigate();
  const [parishId, setParishId] = useState('');
  const [role, setRole] = useState(person.role);
  const [problem, setProblem] = useState('');
  const save = usePlatformSave();
  const name = personName(person);
  const next = parishes.find((parish) => parish.publicId === parishId);
  const submit = (event) => {
    event.preventDefault();
    if (!next) { setProblem('Choisissez la nouvelle paroisse.'); return; }
    save.mutate(() => userService.nominate(person.publicId, { paroisseId: parishId, role }), () => navigate(
      routePath(ROUTES.USER_EDIT, { id: person.publicId }),
      { replace: true, state: { info: `${name} travaille maintenant à ${next.nom}, avec le même identifiant et le même mot de passe.` } },
    ));
  };
  return (
    <form className="page-form" onSubmit={submit}>
      <div className="form-field">
        <label htmlFor="nomination-parish">{current ? 'Nouvelle paroisse' : 'Paroisse'}</label>
        <AppSelect
          id="nomination-parish"
          searchable
          searchPlaceholder="Nom ou doyenné"
          placeholder="Choisir…"
          value={parishId}
          onChange={(value) => { setProblem(''); setParishId(value); }}
          options={parishes.filter((parish) => parish.isActive !== false && parish.publicId !== current?.paroissePublicId).map((parish) => ({ value: parish.publicId, label: [parish.nom, parish.doyenneNom].filter(Boolean).join(', ') }))}
        />
      </div>
      <ChoiceList legend="Son rôle dans cette paroisse" options={parishJobs(next)} value={role} onChange={setRole} />
      {current ? <p>Son accès à {current.paroisseNom} s’arrêtera tout de suite, même si l’application est ouverte sur un appareil.</p> : null}
      {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row"><AppButton type="submit" loading={save.isPending}>Nommer dans cette paroisse</AppButton></div>
    </form>
  );
}

/** Une personne change de paroisse et garde son compte. */
export default function NominationPage() {
  const { id } = useParams();
  const { data: person, error, refetch } = useQuery({ queryKey: ['plateforme', 'personne', id], queryFn: () => userService.getById(id), refetchOnWindowFocus: false });
  const { data: career, error: careerError, refetch: retryCareer } = useAffectations(id);
  const { data: parishes, error: parishError, refetch: retryParishes } = useParishes();
  const failed = error || careerError || parishError;
  return (
    <div className="stack">
      <PageHeader title="Nommer dans une paroisse" subtitle={personName(person)} backTo={routePath(ROUTES.USER_EDIT, { id })} backLabel={personName(person) || 'Utilisateur'} />
      {failed ? <LoadError onRetry={() => { refetch(); retryCareer(); retryParishes(); }}>Impossible de préparer la nomination.</LoadError> : null}
      {!failed && !(person && career && parishes) ? <p className="muted">Chargement…</p> : null}
      {person && career && parishes ? <NominationForm person={person} current={career.find((step) => !step.au)} parishes={parishes} /> : null}
    </div>
  );
}
