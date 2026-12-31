import React from 'react';
import { Link, useLocation } from 'react-router-dom';
import AnswerMark from '../../../components/ui/AnswerMark';
import CheckLine from '../../../components/ui/CheckLine';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { useClergy, useClergySave } from '../../../hooks/queries/useClergy';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { clergyService } from '../../../services/clergy.service';
import { absentText, DUTIES, FORMER, formerText, hasLeft, massesToGive, nextMassesText, serviceText } from '../../../utils/clergy';
import '../liturgy/liturgy.css';

function Line({ member, former, editable }) {
  const away = !former && member.absentUntil;
  const due = !former && member.massesToReassign > 0;
  const details = former ? [formerText(member)] : [
    away ? absentText(member.absentUntil) : serviceText(member),
    due ? massesToGive(member.massesToReassign) : nextMassesText(member.nextMasses),
  ];
  return (
    <li className="row-item team-line">
      <span className="team-line-role">{(former ? FORMER : DUTIES)[member.duty]}</span>
      <div className={due ? 'due' : ''}>
        {former ? null : <AnswerMark state={due || away ? 'none' : 'ok'} />}
        <div><p>{member.name}</p><small>{details.filter(Boolean).join('. ')}</small></div>
      </div>
      {editable ? (
        <div className="team-line-actions">
          {due ? <Link className="text-action" to="/admin/liturgie">Voir les messes</Link> : null}
          <Link className="text-action" aria-label={`Ouvrir la fiche de ${member.name}`} to={`/admin/clerge/${member.id}`}>Ouvrir</Link>
        </div>
      ) : null}
    </li>
  );
}

export default function ClergyPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const { state: arrival } = useLocation();
  const { data, error, isLoading, refetch } = useClergy(activeParish?.id);
  const save = useClergySave(activeParish?.id);
  const editable = has(PERMISSIONS.LITURGY_MANAGE);
  const present = (data?.members || []).filter((member) => !hasLeft(member));
  const former = (data?.members || []).filter(hasLeft);

  return (
    <div className="stack">
      <PageHeader
        title="Clergé"
        subtitle="Le curé et ses collaborateurs directs"
        actions={editable ? <Link className="btn btn-primary" to="/admin/clerge/ajouter">Ajouter une personne</Link> : null}
      />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher le clergé.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !present.length ? <p className="muted" role="status">Personne pour l’instant. Commencez par le curé.</p> : null}
      {present.length ? <ul className="rows">{present.map((member) => <Line key={member.id} member={member} editable={editable} />)}</ul> : null}
      {editable && data?.suggestions.length ? (
        <section aria-labelledby="clerge-connus">
          <h2 id="clerge-connus">Déjà connus dans Missanye</h2>
          <ul className="rows">
            {data.suggestions.map((item) => (
              <li key={item.userId || item.name} className="row-item">
                <div><p>{item.name}</p><small>{item.userId ? `${DUTIES[item.duty]}, a un compte` : 'Célèbre des messes dans les équipes'}</small></div>
                <Link className="text-action" aria-label={`Ajouter ${item.name}`} to="/admin/clerge/ajouter" state={{ suggestion: item }}>Ajouter</Link>
              </li>
            ))}
          </ul>
        </section>
      ) : null}
      {former.length ? (
        <section aria-labelledby="clerge-anciens">
          <h2 id="clerge-anciens">Ont servi ici</h2>
          <ul className="rows">{former.map((member) => <Line key={member.id} member={member} former editable={editable} />)}</ul>
        </section>
      ) : null}
      {data && editable && data.members.length ? (
        <div>
          <CheckLine
            label="Montrer ces noms aux fidèles"
            hint="Sur la page publique de la paroisse : le nom et la fonction, jamais un numéro."
            checked={data.visible}
            disabled={save.isPending}
            onChange={(visible) => save.mutate(() => clergyService.setVisible(activeParish.id, visible))}
          />
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
          {data.visible ? <Link className="text-action" to={`/paroisse/${activeParish.id}`} target="_blank" rel="noreferrer">Voir la page des fidèles</Link> : null}
        </div>
      ) : null}
    </div>
  );
}
