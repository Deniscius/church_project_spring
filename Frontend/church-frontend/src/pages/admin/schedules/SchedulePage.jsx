import React, { useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import CheckLine from '../../../components/ui/CheckLine';
import ChoiceList from '../../../components/ui/ChoiceList';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import TimePicker from '../../../components/ui/TimePicker';
import ViewTabs from '../../../components/ui/ViewTabs';
import WeekDaySelector from '../../../components/ui/WeekDaySelector';
import { WEEK_DAY_LABELS } from '../../../constants/enums';
import { ROUTES } from '../../../constants/routes';
import { useSettingSave } from '../../../hooks/queries/useParishSettings';
import { useTenant } from '../../../hooks/useTenant';
import { scheduleService } from '../../../services/schedule.service';
import { formatJour } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { parishTodayIso } from '../../../utils/parishCalendar';
import { getDayEnumFromDateString } from '../../../utils/schedulingUtils';
import { sortDays } from '../../../utils/weekDays';

const WHEN = [{ value: 'semaine', label: 'Chaque semaine' }, { value: 'date', label: 'À une date précise' }];
const PRICES = [
  { value: 'SPECIALE', label: 'Le tarif des messes spéciales', hint: 'Fête, solennité, célébration exceptionnelle' },
  { value: 'DOMINICALE', label: 'Le tarif du dimanche' },
  { value: 'NORMALE', label: 'Le tarif de semaine' },
];

function ScheduleForm({ parishId, schedule }) {
  const navigate = useNavigate();
  const [when, setWhen] = useState(schedule?.dateSpecifique ? 'date' : 'semaine');
  const [days, setDays] = useState(schedule?.jourSemaine ? [schedule.jourSemaine] : []);
  const [date, setDate] = useState(schedule?.dateSpecifique || '');
  const [time, setTime] = useState(schedule?.heureCelebration?.slice(0, 5) || '');
  const [name, setName] = useState(schedule?.libelle || '');
  const [price, setPrice] = useState(schedule?.natureHonoraire || 'SPECIALE');
  const [only, setOnly] = useState(Boolean(schedule?.uniqueSurParoisse));
  const [shown, setShown] = useState(schedule?.isActive !== false);
  const [removing, setRemoving] = useState(false);
  const [problem, setProblem] = useState('');
  const save = useSettingSave(parishId);
  const back = (info) => navigate(ROUTES.SCHEDULES, { state: { info } });
  const dated = when === 'date';

  const submit = (event) => {
    event.preventDefault();
    const missing = [
      [!dated && !days.length, 'Choisissez le jour.'],
      [dated && !date, 'Choisissez la date.'],
      [!time, 'Choisissez l’heure.'],
    ].find(([test]) => test);
    setProblem(missing ? missing[1] : '');
    if (missing) return;
    const body = (day) => ({
      libelle: name.trim(),
      jourSemaine: day,
      heureCelebration: time,
      isActive: shown,
      paroissePublicId: parishId,
      dateSpecifique: dated ? date : null,
      uniqueSurParoisse: dated && only,
      natureHonoraire: dated ? price : null,
    });
    save.mutate(async () => {
      if (schedule) return scheduleService.update(schedule.publicId, body(dated ? getDayEnumFromDateString(date) : days[0]));
      if (dated) return scheduleService.create(body(getDayEnumFromDateString(date)));
      // Une messe par jour coché : les jours déjà enregistrés se décochent au fur et à mesure.
      for (const day of sortDays(days)) {
        try {
          await scheduleService.create(body(day));
        } catch (error) {
          throw new Error(`${WEEK_DAY_LABELS[day]} : ${error.message}`, { cause: error });
        }
        setDays((current) => current.filter((item) => item !== day));
      }
      return null;
    }, () => back(schedule ? 'Horaire modifié.' : `Messe de ${formatHeure(time)} ajoutée.`));
  };

  return (
    <form className="page-form" onSubmit={submit}>
      <ViewTabs label="Quand a lieu cette messe" options={WHEN} value={when} onChange={(value) => { setProblem(''); setWhen(value); }} />
      {dated ? (
        <div className="form-field">
          <label htmlFor="schedule-date">Date</label>
          <AppInput id="schedule-date" type="date" min={schedule ? undefined : parishTodayIso()} value={date} onChange={(event) => setDate(event.target.value)} />
        </div>
      ) : (
        <div>
          <span className="form-label">{schedule ? 'Jour' : 'Jours'}</span>
          <WeekDaySelector label="Jours de la messe" value={days} onChange={(next) => setDays(schedule ? next.filter((day) => !days.includes(day)) : next)} />
        </div>
      )}
      <div>
        <span className="form-label">Heure</span>
        <TimePicker label="Heure de la messe" value={time} onChange={setTime} />
      </div>
      <div className="form-field">
        <label htmlFor="schedule-name">Nom <span className="optional">(facultatif)</span></label>
        <AppInput id="schedule-name" maxLength={150} placeholder={dated ? 'Ex. Solennité de Marie Auxiliatrice' : 'Ex. Messe du matin'} value={name} onChange={(event) => setName(event.target.value)} />
      </div>
      {dated ? (
        <>
          <ChoiceList legend="Quel tarif pour les fidèles ?" options={PRICES} value={price} onChange={setPrice} />
          <CheckLine label="Seule messe de ce jour-là" hint="Les messes habituelles du jour n’auront pas lieu." checked={only} onChange={setOnly} />
        </>
      ) : null}
      <CheckLine label="Proposer cette messe aux fidèles" checked={shown} onChange={setShown} />
      {problem || (save.error && !removing) ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row">
        <AppButton type="submit" loading={save.isPending}>Enregistrer</AppButton>
        {schedule ? <button type="button" className="text-action danger" onClick={() => { save.reset(); setRemoving(true); }}>Supprimer cette messe</button> : null}
      </div>
      {schedule ? (
        <AppDialog
          open={removing}
          title="Supprimer cette messe ?"
          confirmLabel="Oui, supprimer"
          cancelLabel="Revenir"
          danger
          busy={save.isPending}
          onCancel={() => setRemoving(false)}
          onConfirm={() => save.mutate(() => scheduleService.remove(schedule.publicId), () => back('Messe supprimée.'))}
        >
          <p>
            {schedule.dateSpecifique ? `Le ${formatJour(schedule.dateSpecifique)}` : `Chaque ${WEEK_DAY_LABELS[schedule.jourSemaine].toLocaleLowerCase('fr')}`} à {formatHeure(schedule.heureCelebration)}.
            Les fidèles ne pourront plus la choisir.
          </p>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
    </form>
  );
}

export default function SchedulePage() {
  const { id } = useParams();
  const { activeParish } = useTenant();
  const { data, error, refetch } = useQuery({
    queryKey: ['fiche', 'horaire', id],
    queryFn: () => scheduleService.getById(id),
    enabled: Boolean(id),
    refetchOnWindowFocus: false,
  });
  return (
    <div className="stack">
      <PageHeader title={id ? 'Modifier une messe' : 'Ajouter une messe'} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher cette messe.</LoadError> : null}
      {id && !data && !error ? <p className="muted">Chargement…</p> : null}
      {activeParish?.id && (!id || data) ? <ScheduleForm key={id || 'nouveau'} parishId={activeParish.id} schedule={data} /> : null}
    </div>
  );
}
