import React, { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import ActivityForm from '../../components/life/ActivityForm';
import FileImport from '../../components/life/FileImport';
import AnswerMark from '../../components/ui/AnswerMark';
import AppButton from '../../components/ui/AppButton';
import AppDialog from '../../components/ui/AppDialog';
import BrandLogo from '../../components/ui/BrandLogo';
import LoadError from '../../components/ui/LoadError';
import { leaderRequest } from '../../services/parishLife.service';
import { formatDate } from '../../utils/formatDate';
import { asInput, lineText, plural } from '../../utils/programs';
import { getProgramLink, setProgramLink } from '../../utils/sensitiveNav';
import '../../styles/admin.css';
import './leader.css';

const KEY = ['leader-program'];

/** Le lien quitte l’adresse dès l’ouverture : il ne reste que dans cet onglet. */
function useProgramLink() {
  const [link, setLink] = useState(() => getProgramLink());
  useEffect(() => {
    const take = () => {
      const given = window.location.hash.slice(1);
      if (!given) return;
      setLink(setProgramLink(given));
      window.history.replaceState(window.history.state, '', window.location.pathname);
    };
    take();
    window.addEventListener('hashchange', take);
    return () => window.removeEventListener('hashchange', take);
  }, []);
  return link;
}

function Line({ line, onEdit }) {
  const confirmed = line.state === 'CONFIRMED';
  return (
    <li className="row-item">
      <div>
        <p><strong>{line.title}</strong></p>
        <small>{lineText(line)}</small>
        {line.note ? <small className="due">La paroisse vous écrit : {`«\u00a0${line.note}\u00a0»`}</small> : null}
        {confirmed ? <small className="leader-ok"><AnswerMark state="ok" /> Dans l’agenda</small> : null}
      </div>
      {confirmed ? null : <button type="button" className="text-action" aria-label={`Changer ${line.title}`} onClick={() => onEdit(line)}>Changer</button>}
    </li>
  );
}

function Program({ link }) {
  const queryClient = useQueryClient();
  const [dialog, setDialog] = useState(null);
  const [notice, setNotice] = useState('');
  const { data, error, isLoading, refetch } = useQuery({ queryKey: [...KEY, link], queryFn: () => leaderRequest(link), retry: false });
  const save = useMutation({ mutationFn: (request) => leaderRequest(link, ...request), onSuccess: () => queryClient.invalidateQueries({ queryKey: KEY }) });
  const open = (next) => { save.reset(); setNotice(''); setDialog(next); };
  const act = (request, text) => save.mutate(request, { onSuccess: () => { setDialog(null); setNotice(text); window.scrollTo({ top: 0 }); } });
  useEffect(() => { document.title = data ? `Programme ${data.year.name} | ${data.name}` : 'Programme du groupe | Missanye'; }, [data]);

  if (isLoading) return <main className="leader-main"><p className="muted">Chargement…</p></main>;
  if (error) return <main className="leader-main">{error.status === 404 ? <><h1>Ce lien ne fonctionne plus</h1><p>Demandez-en un nouveau au secrétariat de la paroisse.</p></> : <LoadError onRetry={refetch}>{error.message}</LoadError>}</main>;

  const returned = data.lines.filter((line) => line.note);
  const lines = data.lines.filter((line) => !line.note);
  const { year } = data;
  const given = data.status !== 'OPEN';
  const pending = data.lines.some((line) => line.state === 'DRAFT');
  // Après une remise, un renvoi corrigé ou un ajout repart sans nouvelle démarche.
  const state = data.status === 'VALIDATED' ? 'Validé par la paroisse' : given ? `Remis le ${formatDate(data.submittedAt)}` : year.dueOn ? `À remettre avant le ${formatDate(year.dueOn)}` : 'À remettre à la paroisse';
  return (
    <>
      <header className="leader-top"><BrandLogo size={40} alt="" /><div><strong>{data.name}</strong><small>{data.parish}</small></div></header>
      <main className="leader-main">
        <div><h1>Votre programme {year.name}</h1><p className="muted">{state}</p></div>
        {notice ? <p className="alert-success" role="status">{notice}</p> : null}
        {returned.length ? <section><h2>À corriger</h2><ul className="rows">{returned.map((line) => <Line key={line.id} line={line} onEdit={(item) => open({ kind: 'line', line: item })} />)}</ul></section> : null}
        {dialog?.kind === 'file' ? (
          <FileImport
            year={year}
            places={data.places}
            read={(body) => leaderRequest(link, '/fichier', 'POST', body)}
            add={(found) => save.mutateAsync(['/lignes', 'POST', { lines: found }])}
            onDone={(count) => { setDialog(null); setNotice(plural(count, 'activité ajoutée.', 'activités ajoutées.')); }}
            onCancel={() => setDialog(null)}
          />
        ) : (
          <div className="leader-actions">
            <AppButton variant={lines.length && !given ? 'secondary' : 'primary'} onClick={() => open({ kind: 'line', line: null })}>Ajouter une activité</AppButton>
            <AppButton variant="secondary" onClick={() => open({ kind: 'file' })}>Envoyer un fichier Word ou Excel</AppButton>
          </div>
        )}
        {lines.length ? <section><h2>Déjà notées</h2><ul className="rows">{lines.map((line) => <Line key={line.id} line={line} onEdit={(item) => open({ kind: 'line', line: item })} />)}</ul></section> : null}
        {save.error && !dialog ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        {!given && data.lines.length ? <AppButton loading={save.isPending} onClick={() => act(['/remise', 'POST'], 'Programme remis à la paroisse. Vous pouvez encore ajouter des activités.')}>Remettre à la paroisse</AppButton> : null}
        <p className="muted">{given && !pending ? 'Toutes vos activités sont dans l’agenda de la paroisse.' : 'Le curé ou un vicaire le relit avant qu’il paraisse dans l’agenda.'}</p>
      </main>
      {dialog?.kind === 'line' ? (
        <ActivityForm
          line={dialog.line}
          year={year}
          places={data.places}
          title={dialog.line ? 'Changer l’activité' : 'Ajouter une activité'}
          confirmLabel={dialog.line ? 'Enregistrer' : 'Ajouter au programme'}
          busy={save.isPending}
          error={save.error}
          onClose={() => setDialog(null)}
          before={dialog.line ? <button type="button" className="text-action danger" onClick={() => open({ kind: 'remove', line: dialog.line })}>Retirer du programme</button> : null}
          onSubmit={(values) => act(dialog.line ? [`/lignes/${dialog.line.id}`, 'PUT', asInput(values)] : ['/lignes', 'POST', { lines: [asInput(values)] }], dialog.line ? `« ${values.title} » est à jour.` : `« ${values.title} » est ajoutée.`)}
        />
      ) : null}
      {dialog?.kind === 'remove' ? (
        <AppDialog open danger title={`Retirer « ${dialog.line.title} » ?`} confirmLabel="Oui, retirer" cancelLabel="Garder" busy={save.isPending} onCancel={() => setDialog(null)} onConfirm={() => act([`/lignes/${dialog.line.id}`, 'DELETE'], `« ${dialog.line.title} » est retirée.`)}>
          <p>Elle disparaît de votre programme.</p>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
    </>
  );
}

export default function LeaderProgramPage() {
  const link = useProgramLink();
  return (
    <div className="leader">
      {link ? <Program key={link} link={link} /> : <main className="leader-main"><h1>Programme d’un groupe</h1><p>Ouvrez cette page avec le lien reçu de votre paroisse.</p></main>}
    </div>
  );
}
