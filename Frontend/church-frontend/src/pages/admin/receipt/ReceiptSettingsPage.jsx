import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import EmailChange from '../../../components/admin/EmailChange';
import AppButton from '../../../components/ui/AppButton';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import PdfPreviewModal from '../../../components/ui/PdfPreviewModal';
import PhoneField from '../../../components/ui/PhoneField';
import { useTenant } from '../../../hooks/useTenant';
import { parishService } from '../../../services/parish.service';
import { DEFAULT_PHONE_COUNTRY_ISO, parseStoredPhone, toE164, validatePhoneForCountry } from '../../../utils/phone';
import './receipt.css';

const FILE_NAME = 'recu-modele.pdf';
const LOGO_TYPES = 'image/jpeg,image/png,image/webp,.jpg,.jpeg,.png,.webp';
const LOGO_LIMIT = 2 * 1024 * 1024;

const readImage = (blob) => new Promise((resolve, reject) => {
  const reader = new FileReader();
  reader.onload = () => resolve(reader.result);
  reader.onerror = () => reject(reader.error);
  reader.readAsDataURL(blob);
});

/** Un logo illisible ne doit pas bloquer la page. */
async function loadReceipt(parishId) {
  const parish = await parishService.getById(parishId);
  const logo = parish?.logoPresent ? await parishService.fetchLogoBlob(parishId).then(readImage).catch(() => null) : null;
  return { parish, logo };
}

function Settings({ parishId, parish, logo }) {
  const queryClient = useQueryClient();
  const [phone, setPhone] = useState(() => {
    const stored = parseStoredPhone(parish.telephone || '', DEFAULT_PHONE_COUNTRY_ISO);
    return { countryIso: stored.iso || DEFAULT_PHONE_COUNTRY_ISO, national: stored.national || '' };
  });
  const [preview, setPreview] = useState(false);
  const [message, setMessage] = useState(null);
  const number = toE164(phone.countryIso, phone.national);
  const sample = useMutation({ mutationFn: () => parishService.fetchReceiptSamplePdf(parishId) });
  const save = useMutation({
    mutationFn: ({ action }) => action(),
    onSuccess: async (_, { done }) => {
      await queryClient.invalidateQueries({ queryKey: ['recu', parishId] });
      setMessage({ ok: true, text: done });
    },
    onError: (error) => setMessage({ text: error.message }),
  });

  const pickLogo = (event) => {
    const [file] = event.target.files;
    event.target.value = '';
    if (!file) return;
    if (file.size > LOGO_LIMIT) { setMessage({ text: 'Cette image est trop lourde. Choisissez-en une de 2 Mo au plus.' }); return; }
    save.mutate({ action: () => parishService.uploadLogo(parishId, file), done: 'Logo enregistré.' });
  };
  const savePhone = (event) => {
    event.preventDefault();
    const check = phone.national.trim() ? validatePhoneForCountry(phone.countryIso, phone.national) : { ok: true };
    if (!check.ok) { setMessage({ text: check.message || 'Vérifiez le numéro.' }); return; }
    save.mutate({
      action: () => parishService.updateCoordonnees(parishId, {
        email: parish.email || '', telephone: number || '', nomBanque: parish.nomBanque || '', titulaireCompte: parish.titulaireCompte || '', ibanOrRib: parish.ibanOrRib || '',
      }),
      done: 'Téléphone enregistré.',
    });
  };
  const withFile = (open) => {
    const url = URL.createObjectURL(sample.data);
    open(url);
    window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
  };

  return (
    <>
      <section>
        <h2>En-tête du reçu</h2>
        <div className="receipt-head">
          {logo ? <img src={logo} alt="Logo de la paroisse" /> : <span className="receipt-nologo">Sans logo</span>}
          <p><small>Archidiocèse de Lomé</small><strong>{parish.nom}</strong>{[parish.email, number || parish.telephone].filter(Boolean).join(', ')}</p>
        </div>
        <div className="button-row">
          <AppButton onClick={() => { setPreview(true); sample.mutate(); }}>Voir le reçu entier</AppButton>
          <label className={`btn btn-secondary${save.isPending ? ' is-disabled' : ''}`}>
            {logo ? 'Changer le logo' : 'Ajouter un logo'}
            <input className="sr-only" type="file" accept={LOGO_TYPES} disabled={save.isPending} onChange={pickLogo} />
          </label>
          {logo ? <button type="button" className="text-action" disabled={save.isPending} onClick={() => save.mutate({ action: () => parishService.removeLogo(parishId), done: 'Logo retiré.' })}>Retirer le logo</button> : null}
        </div>
      </section>
      {message ? <p className={message.ok ? 'alert-success' : 'alert-error'} role={message.ok ? 'status' : 'alert'}>{message.text}</p> : null}
      <form className="page-form" onSubmit={savePhone}>
        <div className="form-field">
          <label htmlFor="receipt-phone-national">Téléphone de la paroisse</label>
          <PhoneField id="receipt-phone" countryIso={phone.countryIso} national={phone.national} disabled={save.isPending} onChange={(next) => { setMessage(null); setPhone(next); }} />
        </div>
        <div className="button-row"><AppButton type="submit" variant="secondary" loading={save.isPending}>Enregistrer le téléphone</AppButton></div>
      </form>
      <section>
        <h2>E-mail de la paroisse</h2>
        <EmailChange
          id="receipt-email"
          current={parish.email}
          verified={parish.emailVerified}
          send={(email) => parishService.sendEmailCode(parishId, email)}
          confirm={(code) => parishService.confirmEmail(parishId, code)}
          onSaved={async () => { await queryClient.invalidateQueries({ queryKey: ['recu', parishId] }); setMessage({ ok: true, text: 'Adresse e-mail confirmée.' }); }}
          hint="Écrite sur les reçus. Les nouvelles des virements y arrivent."
        />
      </section>
      <PdfPreviewModal
        open={preview}
        title="Exemple de reçu"
        pdfBlob={sample.data}
        fileName={FILE_NAME}
        loading={sample.isPending}
        error={sample.error ? 'Le reçu n’a pas pu être préparé. Fermez puis réessayez.' : null}
        onClose={() => setPreview(false)}
        onDownload={sample.data ? () => withFile((url) => { const link = document.createElement('a'); link.href = url; link.download = FILE_NAME; link.click(); }) : undefined}
        onOpenInTab={sample.data ? () => withFile((url) => window.open(url, '_blank', 'noopener,noreferrer')) : undefined}
      />
    </>
  );
}

export default function ReceiptSettingsPage() {
  const { activeParish } = useTenant();
  const parishId = activeParish?.publicId || activeParish?.id;
  const { data, error, refetch } = useQuery({
    queryKey: ['recu', parishId],
    queryFn: () => loadReceipt(parishId),
    enabled: Boolean(parishId),
    refetchOnWindowFocus: false,
  });
  const open = ['ACTIVE', 'EN_TOLERANCE'].includes(data?.parish?.statutTenant);
  return (
    <div className="stack">
      <PageHeader title="Reçu" subtitle="Le papier remis au fidèle après sa demande" />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher le reçu.</LoadError> : null}
      {!data && !error ? <p className="muted">Chargement…</p> : null}
      {data && !open ? <p role="status">Vous pourrez ajouter votre logo dès que l’inscription de la paroisse sera validée.</p> : null}
      {data && open ? <Settings key={parishId} parishId={parishId} parish={data.parish} logo={data.logo} /> : null}
    </div>
  );
}
