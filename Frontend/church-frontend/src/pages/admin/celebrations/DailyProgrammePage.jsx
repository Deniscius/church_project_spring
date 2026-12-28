import React, { useMemo, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import DaySlotsDialog from '../../../components/admin/DaySlotsDialog';
import PageHeader from '../../../components/ui/PageHeader';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import LoadError from '../../../components/ui/LoadError';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES, routePath } from '../../../constants/routes';
import { parishProgrammeKeys, useParishProgrammeQuery } from '../../../hooks/queries/useParishProgramme';
import { useInvalidateParishCelebrations, useParishCelebrationsForDay } from '../../../hooks/queries/useParishCelebrations';
import { qk } from '../../../hooks/queries/usePublicReferentiel';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { dashboardService } from '../../../services/dashboard.service';
import { scheduleService } from '../../../services/schedule.service';
import { addDays } from '../../../utils/celebrationSlots';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { massesOfDay } from '../../../utils/massesOfDay';
import { parishTodayIso } from '../../../utils/parishCalendar';
import { isCelebrationSlotAvailable } from '../../../utils/schedulingUtils';
import './celebrations.css';

function itemState(item) {
  if (item.celebre) return { label: 'Célébrée' };
  if (item.statutDemande === 'EN_ATTENTE') return { label: 'À accepter', due: true };
  if (!item.disponible && item.indisponibiliteMotif) return { label: item.indisponibiliteMotif };
  if (item.statutPaiement !== 'PAYE') return { label: 'Pas encore payée', due: true };
  return { label: 'Payée' };
}

export default function DailyProgrammePage() {
  const { date } = useParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const invalidateCelebrations = useInvalidateParishCelebrations();
  const [moving, setMoving] = useState(null);
  const [slot, setSlot] = useState('');
  const [dialog, setDialog] = useState(null);
  const [info, setInfo] = useState('');

  const parishId = activeParish?.id;
  const celebrations = useParishCelebrationsForDay(parishId, date);
  const programme = useParishProgrammeQuery(parishId, { debut: date, fin: date });
  const day = (programme.data || []).find((item) => item.date === date) || null;
  const masses = useMemo(() => massesOfDay(day?.creneaux, celebrations.data), [day, celebrations.data]);
  const slots = (day?.creneaux || []).filter((item) => isCelebrationSlotAvailable(date, item.heureCelebration));
  const past = date < parishTodayIso();
  const special = Boolean(day?.modeProgramme && day.modeProgramme !== 'HEBDOMADAIRE');
  const canEditSlots = has(PERMISSIONS.SCHEDULE_MANAGE) && !past;

  const refresh = () => Promise.all([
    invalidateCelebrations(parishId),
    queryClient.invalidateQueries({ queryKey: parishProgrammeKeys.all(parishId) }),
    queryClient.invalidateQueries({ queryKey: qk.horairesParish(parishId) }),
    queryClient.invalidateQueries({ queryKey: qk.horairesPublicActives }),
  ]);
  const change = useMutation({
    mutationFn: ({ action }) => action(),
    onSuccess: (_, { done }) => { setDialog(null); setMoving(null); setInfo(done); return refresh(); },
  });
  const open = (setter, value) => { change.reset(); setInfo(''); setter(value); };
  const failure = change.error ? (change.error.message || 'La modification n’a pas pu être enregistrée.') : '';
  const goTo = (iso) => routePath(ROUTES.DAILY_PROGRAMME, { date: iso });

  return (
    <div className="stack">
      <PageHeader
        title={majuscule(formatJour(date))}
        subtitle={past ? 'Journée passée' : null}
        backTo={ROUTES.DASHBOARD}
        backLabel="Aujourd’hui"
      />
      <nav className="day-nav" aria-label="Changer de jour">
        <Link className="btn btn-secondary" to={goTo(addDays(date, -1))}>Veille</Link>
        <input type="date" className="input" aria-label="Aller à une date" value={date} onChange={(event) => event.target.value && navigate(goTo(event.target.value))} />
        <Link className="btn btn-secondary" to={goTo(addDays(date, 1))}>Lendemain</Link>
      </nav>
      {info ? <p className="alert-success" role="status">{info}</p> : null}

      {celebrations.error || programme.error ? (
        <LoadError onRetry={() => { celebrations.refetch(); programme.refetch(); }}>Impossible d’afficher les messes de ce jour.</LoadError>
      ) : null}
      {celebrations.isLoading || programme.isLoading ? <p className="muted">Chargement…</p> : (
        <div className="masses">
          {masses.map((mass) => (
            <section key={mass.key || 'sans-heure'} aria-labelledby={`messe-${mass.key}`}>
              <header>
                <h2 id={`messe-${mass.key}`}>
                  {formatHeure(mass.heure) || 'Heure à fixer'}
                  {mass.libelle ? <span>{mass.libelle}</span> : null}
                </h2>
              </header>
              {mass.items.length ? (
                <ul className="rows">
                  {mass.items.map((item) => {
                    const state = itemState(item);
                    return (
                      <li key={item.demandeDatePublicId} className="row-item">
                        <div>
                          <p>{item.intention}</p>
                          <small>
                            <Link to={`${ROUTES.REQUESTS}/${item.demandePublicId}`} state={{ from: goTo(date) }}>{item.fidele || 'Voir la demande'}</Link>
                            {', '}<span className={state.due ? 'due' : ''}>{state.label.toLowerCase()}</span>
                          </small>
                        </div>
                        {has(PERMISSIONS.DEMAND_EDIT) && item.modifiable && slots.length > 1 ? (
                          <button
                            type="button"
                            className="text-action"
                            aria-label={`Changer l’heure : ${item.intention}`}
                            onClick={() => { open(setMoving, item); setSlot(item.horairePublicId || ''); }}
                          >
                            Changer l’heure
                          </button>
                        ) : null}
                      </li>
                    );
                  })}
                </ul>
              ) : <p className="muted">Aucune intention</p>}
            </section>
          ))}
          {masses.length ? null : <p className="muted">Aucune messe ce jour-là.</p>}
        </div>
      )}

      {day && (canEditSlots || special) ? (
        <div className="day-foot">
          {special ? <p>Ce jour a ses propres horaires, différents de la semaine habituelle.</p> : null}
          {canEditSlots ? (
            <div className="button-row">
              <AppButton variant="secondary" onClick={() => open(setDialog, 'slots')}>Modifier les messes de ce jour</AppButton>
              {special ? <AppButton variant="secondary" onClick={() => open(setDialog, 'reset')}>Reprendre la semaine habituelle</AppButton> : null}
            </div>
          ) : null}
        </div>
      ) : null}

      <AppDialog
        open={Boolean(moving)}
        title="À quelle heure lire cette intention ?"
        confirmLabel="Enregistrer"
        cancelLabel="Revenir"
        busy={change.isPending}
        onCancel={() => setMoving(null)}
        onConfirm={() => slot && change.mutate({
          action: () => dashboardService.updateCelebrationSchedule(parishId, moving.demandeDatePublicId, slot),
          done: 'Heure changée. Le jour reste le même.',
        })}
      >
        <p>{moving?.intention}</p>
        <div className="slot-choice" role="group" aria-label="Heure">
          {slots.map((item) => (
            <button key={item.horairePublicId} type="button" aria-pressed={item.horairePublicId === slot} onClick={() => setSlot(item.horairePublicId)}>
              {formatHeure(item.heureCelebration)}
              {item.libelle ? <small>{item.libelle}</small> : null}
            </button>
          ))}
        </div>
        {failure ? <p className="alert-error" role="alert">{failure}</p> : null}
      </AppDialog>

      {dialog === 'slots' ? (
        <DaySlotsDialog
          date={date}
          slots={day?.creneaux}
          busy={change.isPending}
          error={failure}
          onClose={() => setDialog(null)}
          onSave={(creneaux) => change.mutate({
            action: () => scheduleService.updateProgrammeForDate(parishId, date, creneaux),
            done: 'Messes de ce jour enregistrées. Les intentions déjà inscrites gardent leur heure.',
          })}
        />
      ) : null}
      <AppDialog
        open={dialog === 'reset'}
        title="Reprendre la semaine habituelle ?"
        confirmLabel="Oui, reprendre"
        cancelLabel="Revenir"
        busy={change.isPending}
        onCancel={() => setDialog(null)}
        onConfirm={() => change.mutate({
          action: () => scheduleService.resetProgrammeForDate(parishId, date),
          done: 'Ce jour suit de nouveau la semaine habituelle.',
        })}
      >
        <p>Les heures propres au {formatJour(date)} sont retirées. Les intentions déjà inscrites gardent leur heure.</p>
        {failure ? <p className="alert-error" role="alert">{failure}</p> : null}
      </AppDialog>
    </div>
  );
}
