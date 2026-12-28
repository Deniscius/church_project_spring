import React, { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import SubscriptionCard from '../../../components/admin/SubscriptionCard';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import PdfPreviewModal from '../../../components/ui/PdfPreviewModal';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { usePlatformSave, useRegistrations, useSubscriptionOffers, useSubscriptions } from '../../../hooks/queries/usePlatform';
import { usePermissions } from '../../../hooks/usePermissions';
import { inscriptionService } from '../../../services/inscription.service';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatDate, formatJour } from '../../../utils/formatDate';
import { planName } from '../../../utils/subscriptions';
import { registrationState } from './registrationState';

const JOBS = { ADMIN: 'administrateur', GESTIONNAIRE: 'curé', SECRETAIRE: 'secrétaire', CONSULTATION: 'comptable' };

function Contact({ email, phone }) {
  if (!email && !phone) return 'Non renseigné';
  return (
    <>
      {phone ? <div><a className="linkish" href={`tel:${phone}`}>{phone}</a></div> : null}
      {email ? <div><a className="linkish" href={`mailto:${email}`}>{email}</a></div> : null}
    </>
  );
}

function save(file) {
  const link = document.createElement('a');
  link.href = file.url;
  link.download = file.name;
  link.click();
}

/** Le document s’ouvre dans la page : image ou PDF, sans nouvel onglet. */
function Documents({ registration }) {
  const [file, setFile] = useState(null);
  const url = file?.url;
  useEffect(() => () => { if (url) URL.revokeObjectURL(url); }, [url]);
  const load = useMutation({
    mutationFn: async ({ type, title }) => {
      const blob = await inscriptionService.downloadDocument(registration.publicId, type);
      const image = blob.type.startsWith('image/');
      return { blob, title, image, url: URL.createObjectURL(blob), name: `${type}.${image ? blob.type.split('/')[1] : 'pdf'}` };
    },
    onSuccess: setFile,
  });
  const documents = [
    { type: 'mandat', title: 'Mandat du curé', present: registration.mandatCurePresent },
    { type: 'cni', title: 'Pièce d’identité', present: registration.adminCniPresent },
  ];
  return (
    <section className="card" aria-labelledby="documents-title">
      <div className="section-head"><h2 id="documents-title">Documents à vérifier</h2></div>
      <ul className="rows">
        {documents.map((item) => (
          <li key={item.type} className="row-item">
            <div><p><strong>{item.title}</strong></p></div>
            {item.present
              ? <button type="button" className="text-action" aria-label={`Ouvrir : ${item.title}`} disabled={load.isPending} onClick={() => load.mutate(item)}>Ouvrir</button>
              : <span className="due">Manquant</span>}
          </li>
        ))}
      </ul>
      {load.isPending ? <p role="status">Ouverture du document…</p> : null}
      {load.error ? <p className="alert-error" role="alert">{load.error.message}</p> : null}
      {file?.image ? (
        <AppDialog open size="lg" title={file.title} confirmLabel="Télécharger" cancelLabel="Fermer" onCancel={() => setFile(null)} onConfirm={() => save(file)}>
          <img className="document-image" src={file.url} alt={file.title} />
        </AppDialog>
      ) : null}
      {file && !file.image ? <PdfPreviewModal open title={file.title} pdfBlob={file.blob} fileName={file.name} onClose={() => setFile(null)} onDownload={() => save(file)} /> : null}
    </section>
  );
}

function Decision({ registration, onAccepted }) {
  const action = usePlatformSave();
  const [dialog, setDialog] = useState('');
  const [reason, setReason] = useState('');
  const [problem, setProblem] = useState('');
  const open = (next) => { action.reset(); setProblem(''); setDialog(next); };
  const close = () => setDialog('');
  const refuse = () => {
    if (reason.trim().length < 8) { setProblem('Expliquez le refus en quelques mots.'); return; }
    action.mutate(() => inscriptionService.rejeter(registration.publicId, reason.trim()), close);
  };
  const missing = !registration.mandatCurePresent || !registration.adminCniPresent;
  return (
    <>
      {missing ? <p className="due">Il manque un document : la paroisse ne peut pas être acceptée. Demandez-lui de refaire son inscription.</p> : null}
      <div className="button-row">
        {missing ? null : <AppButton onClick={() => open('accept')}>Accepter la paroisse</AppButton>}
        <button type="button" className="text-action danger" onClick={() => open('refuse')}>Refuser</button>
      </div>
      <AppDialog open={dialog === 'accept'} title={`Accepter ${registration.nomParoisse} ?`} confirmLabel="Oui, accepter" cancelLabel="Revenir" busy={action.isPending} onCancel={close} onConfirm={() => action.mutate(() => inscriptionService.approuver(registration.publicId), (result) => { close(); onAccepted(result); })}>
        <p>La paroisse et le compte de {registration.adminPrenom} {registration.adminNom} sont créés. L’accès s’ouvrira après le paiement de l’abonnement.</p>
        {action.error ? <p className="alert-error" role="alert">{action.error.message}</p> : null}
      </AppDialog>
      <AppDialog open={dialog === 'refuse'} danger title={`Refuser ${registration.nomParoisse} ?`} confirmLabel="Refuser" cancelLabel="Revenir" busy={action.isPending} onCancel={close} onConfirm={refuse}>
        <div className="dialog-form">
          <div className="form-field">
            <label htmlFor="refusal-reason">Pourquoi ?</label>
            <textarea id="refusal-reason" className="input" rows={3} maxLength={500} aria-describedby="refusal-hint" value={reason} onChange={(event) => { setProblem(''); setReason(event.target.value); }} />
            <small id="refusal-hint">{registration.adminPrenom} recevra ce texte par e-mail.</small>
          </div>
          {problem || action.error ? <p className="alert-error" role="alert">{problem || action.error.message}</p> : null}
        </div>
      </AppDialog>
    </>
  );
}

function Registration({ registration }) {
  const { has } = usePermissions();
  const { data: offers = [] } = useSubscriptionOffers();
  const accepted = registration.statut === 'APPROUVEE';
  const subscriptions = useSubscriptions(accepted);
  const [welcome, setWelcome] = useState(null);
  const admin = `${registration.adminPrenom} ${registration.adminNom}`;
  const contact = (person) => <Contact email={person.email} phone={person.telephone} />;

  return (
    <>
      {welcome ? <p className="alert-success" role="status">Paroisse acceptée.{welcome.emailParoisse ? ` Son adresse e-mail est ${welcome.emailParoisse}.` : ''}{registration.paroisseActive ? '' : ' Il reste à ouvrir son accès.'}</p> : null}
      {registration.statut === 'REJETEE' ? <p className="alert-info">Inscription refusée.{registration.message ? ` Motif envoyé : ${registration.message}` : ''}</p> : null}
      {accepted && subscriptions.data && registration.paroissePublicId ? (
        <SubscriptionCard
          parish={{ id: registration.paroissePublicId, name: registration.nomParoisse, active: registration.paroisseActive === true }}
          subscription={subscriptions.data.find((row) => row.paroissePublicId === registration.paroissePublicId)}
          usualPlan={registration.planAbonnement}
        />
      ) : null}
      {accepted && subscriptions.error ? <LoadError onRetry={subscriptions.refetch}>Impossible d’afficher l’abonnement.</LoadError> : null}
      {accepted ? (
        <p>
          {admin} se connecte avec l’identifiant <strong>{registration.adminUsername}</strong> et le mot de passe reçu par e-mail{registration.paroisseActive ? '' : ', dès que l’accès est ouvert'}.
          {registration.paroissePublicId && has(PERMISSIONS.PARISH_READ) ? <>{' '}<Link className="linkish" to={`${ROUTES.PARISHES}/${registration.paroissePublicId}`}>Voir la fiche de la paroisse</Link></> : null}
        </p>
      ) : null}
      <section className="card" aria-labelledby="request-title">
        <div className="section-head"><h2 id="request-title">Le dossier</h2><span className="muted">Déposé {formatJour(registration.createdAt)}</span></div>
        <dl className="facts">
          <div><dt>Adresse</dt><dd>{registration.adresse}</dd></div>
          <div><dt>Doyenné</dt><dd>{registration.doyenneNom || 'Non renseigné'}</dd></div>
          <div><dt>Paroisse</dt><dd>{contact(registration)}</dd></div>
          <div><dt>Responsable</dt><dd><div>{admin}</div>{contact({ email: registration.adminEmail, telephone: registration.adminTelephone })}</dd></div>
          <div><dt>Formule choisie</dt><dd>{planName(registration.planAbonnement, offers)}, {formatCurrency(registration.montantAbonnement)}</dd></div>
          {registration.abonnementFinAt ? <div><dt>Abonnée jusqu’au</dt><dd>{formatDate(registration.abonnementFinAt)}</dd></div> : null}
          {registration.message && registration.statut !== 'REJETEE' ? <div><dt>Message</dt><dd>{registration.message}</dd></div> : null}
          {(registration.membres || []).map((member) => (
            <div key={member.username || `${member.prenom}${member.nom}`}><dt>Équipe</dt><dd><div>{member.prenom} {member.nom}{JOBS[member.roleParoisse] ? `, ${JOBS[member.roleParoisse]}` : ''}</div>{contact(member)}</dd></div>
          ))}
        </dl>
      </section>
      {registration.statut === 'SOUMISE' ? (
        <>
          <Documents registration={registration} />
          {has(PERMISSIONS.PARISH_REGISTRATION_MANAGE) ? <Decision registration={registration} onAccepted={setWelcome} /> : <p className="muted">Votre compte peut seulement consulter ce dossier.</p>}
        </>
      ) : <p className="muted">Le mandat et la pièce d’identité sont effacés dès que la réponse est donnée.</p>}
    </>
  );
}

export default function InscriptionPage() {
  const { id } = useParams();
  const { data, isLoading, error, refetch } = useRegistrations();
  const registration = data?.find((row) => row.publicId === id);
  return (
    <div className="stack">
      <PageHeader title={registration?.nomParoisse || 'Inscription'} subtitle={registration ? registrationState(registration).label : null} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher ce dossier.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !registration ? <p role="status">Ce dossier n’existe plus.</p> : null}
      {registration ? <Registration key={id} registration={registration} /> : null}
    </div>
  );
}
