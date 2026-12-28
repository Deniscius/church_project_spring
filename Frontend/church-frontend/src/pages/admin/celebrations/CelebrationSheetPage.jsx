import React, { useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import PageHeader from '../../../components/ui/PageHeader';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import LoadError from '../../../components/ui/LoadError';
import PdfPreviewModal from '../../../components/ui/PdfPreviewModal';
import ViewTabs from '../../../components/ui/ViewTabs';
import { PERMISSIONS } from '../../../constants/roles';
import { useToast } from '../../../contexts/toast.context';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { celebrationService } from '../../../services/celebration.service';
import { requestService } from '../../../services/request.service';
import { addDays } from '../../../utils/celebrationSlots';
import { formatJour, formatPart, majuscule } from '../../../utils/formatDate';
import { formatHeure, formatTime } from '../../../utils/formatTime';
import { parishTodayIso } from '../../../utils/parishCalendar';
import { formatFideleName } from '../../../utils/personName';
import { validateIntention } from '../../../utils/publicDemandeValidation';
import './celebrations.css';

const ISO_DAY = /^\d{4}-\d{2}-\d{2}$/;

function dayLabel(iso, today) {
  if (iso === today) return 'Aujourd’hui';
  return majuscule(formatPart(iso, { weekday: 'short', day: 'numeric' })).replace(/ 1$/, ' 1er');
}

/** Lomé est à UTC+0 : une messe est passée dès que son heure l’est. */
const isPast = (date, heure) => Date.parse(`${date}T${formatTime(heure) || '00:00'}:00Z`) <= Date.now();

export default function CelebrationSheetPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const toast = useToast();
  const queryClient = useQueryClient();
  const [params, setParams] = useSearchParams();
  const [withUnpaid, setWithUnpaid] = useState(false);
  const [editing, setEditing] = useState(null);
  const [draft, setDraft] = useState('');
  const [draftError, setDraftError] = useState('');
  const [sheet, setSheet] = useState(null);

  const today = parishTodayIso();
  const asked = params.get('date') || '';
  const date = ISO_DAY.test(asked) ? asked : today;
  const parishId = activeParish?.id;
  const canCorrect = has(PERMISSIONS.DEMAND_EDIT);
  const canConfirm = has(PERMISSIONS.CELEBRATION_MANAGE);

  const listKey = ['celebrations', parishId];
  const list = useQuery({
    queryKey: [...listKey, date, withUnpaid],
    queryFn: () => celebrationService.listByParishAndDate(parishId, { date, inclureNonPayees: withUnpaid }),
    enabled: Boolean(parishId),
    // Un autre poste peut encaisser ou corriger une intention pendant qu’on lit la feuille.
    refetchInterval: 20_000,
    placeholderData: keepPreviousData,
  });
  const masses = list.data || [];
  const refresh = () => queryClient.invalidateQueries({ queryKey: listKey });

  const correct = useMutation({
    mutationFn: () => requestService.updateIntention(editing.demandePublicId, draft.trim()),
    onSuccess: () => { setEditing(null); toast.success('Intention corrigée.'); refresh(); },
    onError: (error) => setDraftError(error.message || 'L’intention n’a pas pu être corrigée.'),
  });
  const confirm = useMutation({
    mutationFn: async (items) => {
      for (const item of items) await celebrationService.markCelebrated(item.demandeDatePublicId);
    },
    onSuccess: () => toast.success('Messe notée comme célébrée.'),
    onError: (error) => toast.error(error.message || 'La messe n’a pas pu être notée comme célébrée.'),
    onSettled: refresh,
  });

  const saveIntention = () => {
    const check = validateIntention({ intention: draft });
    setDraftError(check.ok ? '' : check.errors[0]);
    if (check.ok) correct.mutate();
  };

  const print = async (heure) => {
    const suffix = heure ? `-${formatTime(heure).replace(':', 'h')}` : '';
    setSheet({ loading: true, name: `intentions-${date}${suffix}.pdf` });
    try {
      const blob = await celebrationService.downloadFeuillePdf(parishId, {
        date,
        inclureNonPayees: withUnpaid,
        heures: heure ? [formatTime(heure)] : [],
      });
      setSheet((current) => current && { ...current, loading: false, blob });
    } catch (error) {
      setSheet((current) => current && { ...current, loading: false, error: error.message || 'La feuille n’a pas pu être préparée.' });
    }
  };
  const download = () => {
    const url = URL.createObjectURL(sheet.blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = sheet.name;
    link.click();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  const goTo = (iso) => setParams(iso === today ? {} : { date: iso }, { replace: true });
  // La prochaine messe est celle qu’on vient le plus souvent imprimer.
  const nextMass = masses.find((mass) => mass.heure && !isPast(date, mass.heure));
  const days = Array.from({ length: 4 }, (_, i) => addDays(today, i));

  return (
    <div className="stack">
      <PageHeader
        title="Intentions à lire"
        subtitle={majuscule(formatJour(date))}
        actions={masses.length > 1 ? <AppButton variant="secondary" onClick={() => print()}>Imprimer toutes les messes</AppButton> : null}
      />
      <div className="list-head day-tabs">
        <ViewTabs
          label="Jour"
          options={days.map((iso) => ({ value: iso, label: dayLabel(iso, today) }))}
          value={date}
          onChange={goTo}
        />
        <div className="list-filter">
          <label htmlFor="sheet-date">Autre jour</label>
          <input id="sheet-date" type="date" className="input" value={date} onChange={(event) => event.target.value && goTo(event.target.value)} />
        </div>
      </div>
      <label className="check-line">
        <input type="checkbox" checked={withUnpaid} onChange={(event) => setWithUnpaid(event.target.checked)} />
        Montrer aussi les demandes pas encore payées
      </label>

      {list.error ? <LoadError onRetry={list.refetch}>Impossible d’afficher les intentions.</LoadError> : null}
      {list.isLoading ? <p className="muted">Chargement…</p> : null}
      {!list.isLoading && !list.error && !masses.length ? (
        <p className="muted" role="status">Aucune intention à lire {date === today ? 'aujourd’hui' : 'ce jour-là'}.</p>
      ) : null}

      <div className="masses" aria-busy={list.isPlaceholderData}>
        {masses.map((mass) => {
          const items = mass.intentions || [];
          const toConfirm = canConfirm && isPast(date, mass.heure)
            ? items.filter((item) => !item.celebre && item.statutPaiement === 'PAYE')
            : [];
          const key = formatTime(mass.heure) || 'sans-heure';
          return (
            <section key={key} aria-labelledby={`messe-${key}`}>
              <header>
                <h2 id={`messe-${key}`}>
                  {formatHeure(mass.heure) || 'Heure à fixer'}
                  {mass.libelleMesse && mass.heure ? <span>{mass.libelleMesse}</span> : null}
                </h2>
                {toConfirm.length ? (
                  <button type="button" className="text-action" disabled={confirm.isPending} onClick={() => confirm.mutate(toConfirm)}>
                    Messe célébrée
                  </button>
                ) : null}
                {mass.heure || masses.length === 1 ? (
                  <AppButton
                    variant={mass === nextMass ? 'primary' : 'secondary'}
                    onClick={() => print(mass.heure)}
                  >
                    {mass.heure ? `Imprimer la messe de ${formatHeure(mass.heure)}` : 'Imprimer'}
                  </AppButton>
                ) : null}
              </header>
              <ul className="rows">
                {items.map((item) => (
                  <li key={item.demandeDatePublicId} className="row-item">
                    <div>
                      <p>{item.intention}</p>
                      <small>
                        {['Demandé par ' + formatFideleName(item.demandeurPrenom, item.demandeurNom).replace(/^Un\(e\)/, 'un(e)'),
                          item.nombreCelebration > 1 ? `messe ${item.ordre} sur ${item.nombreCelebration}` : '',
                          item.celebre ? 'célébrée' : ''].filter(Boolean).join(', ')}
                      </small>
                      {item.statutPaiement !== 'PAYE' ? <small className="due">Pas encore payée</small> : null}
                    </div>
                    {canCorrect && !item.celebre ? (
                      <button
                        type="button"
                        className="text-action"
                        aria-label={`Corriger : ${item.intention}`}
                        onClick={() => { setEditing(item); setDraft(item.intention || ''); setDraftError(''); }}
                      >
                        Corriger
                      </button>
                    ) : null}
                  </li>
                ))}
              </ul>
            </section>
          );
        })}
      </div>

      <AppDialog
        open={Boolean(editing)}
        title="Corriger l’intention"
        confirmLabel="Enregistrer"
        cancelLabel="Revenir"
        busy={correct.isPending}
        size="lg"
        promptLabel="Texte lu pendant la messe"
        promptValue={draft}
        onPromptChange={setDraft}
        promptRows={4}
        onCancel={() => setEditing(null)}
        onConfirm={saveIntention}
      >
        {draftError ? <p className="alert-error" role="alert">{draftError}</p> : null}
      </AppDialog>

      <PdfPreviewModal
        open={Boolean(sheet)}
        title="Feuille d’intentions"
        pdfBlob={sheet?.blob}
        fileName={sheet?.name}
        loading={Boolean(sheet?.loading)}
        error={sheet?.error}
        onClose={() => setSheet(null)}
        onDownload={download}
      />
    </div>
  );
}
