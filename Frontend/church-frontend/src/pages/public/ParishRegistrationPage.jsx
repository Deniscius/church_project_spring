import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import LoadState from '../../components/public/LoadState';
import AppButton from '../../components/ui/AppButton';
import AppInput from '../../components/ui/AppInput';
import AppSelect from '../../components/ui/AppSelect';
import EmailInput from '../../components/ui/EmailInput';
import PhoneField from '../../components/ui/PhoneField';
import { inscriptionService } from '../../services/inscription.service';
import { catalogueQuery } from '../../services/http/catalogue';
import { formatCurrency } from '../../utils/formatCurrency';
import { emailError } from '../../utils/email';
import { sanitizePersonNameInput, personNameError } from '../../utils/personName';
import { DEFAULT_PHONE_COUNTRY_ISO, validateOptionalPhone } from '../../utils/phone';

const TITLES = ['Votre paroisse', 'Vos coordonnées', 'Documents et abonnement'];
const ACCEPT_DOCS = 'application/pdf,image/jpeg,image/png,.pdf,.jpg,.jpeg,.png';
const MAX_DOC_BYTES = 5 * 1024 * 1024;

const emptyForm = {
  nomParoisse: '',
  adresse: '',
  telephone: '',
  telephoneCountryIso: DEFAULT_PHONE_COUNTRY_ISO,
  telephoneNational: '',
  doyennePublicId: '',
  planAbonnement: '',
  adminNom: '',
  adminPrenom: '',
  adminEmail: '',
  adminTelephone: '',
  adminTelephoneCountryIso: DEFAULT_PHONE_COUNTRY_ISO,
  adminTelephoneNational: '',
  adminUsername: '',
  otpProof: '',
};

function fileProblem(file) {
  if (!file) return 'Ajoutez ce document.';
  if (file.size > MAX_DOC_BYTES) return 'Ce fichier dépasse 5 Mo. Choisissez-en un plus léger.';
  const known = /pdf|jpe?g|png/.test((file.type || '').toLowerCase()) || /\.(pdf|jpe?g|png)$/i.test(file.name || '');
  return known ? '' : 'Choisissez un PDF ou une photo (JPEG ou PNG).';
}

const durationLabel = (months) => (months === 1 ? '1 mois' : months === 12 ? '1 an' : `${months} mois`);

function Problem({ id, text }) {
  return text ? <p id={id} className="field-error" role="alert">{text}</p> : null;
}

function DocumentField({ id, label, file, problem, onChange }) {
  return (
    <div className="form-field">
      <span className="document-label" id={`${id}-nom`}>{label}</span>
      <label className={`document-field${file ? ' is-filled' : ''}`}>
        <input
          id={id}
          type="file"
          accept={ACCEPT_DOCS}
          aria-labelledby={`${id}-nom`}
          aria-describedby={problem ? `${id}-erreur` : undefined}
          aria-invalid={Boolean(problem)}
          onChange={(event) => { if (event.target.files?.[0]) onChange(event.target.files[0]); }}
        />
        <span>{file ? file.name : 'Aucun fichier'}</span>
        <strong>{file ? 'Changer' : 'Ajouter'}</strong>
      </label>
      <Problem id={`${id}-erreur`} text={problem} />
    </div>
  );
}

export default function ParishRegistrationPage() {
  const [step, setStep] = useState(1);
  const [form, setForm] = useState(emptyForm);
  const [otpCode, setOtpCode] = useState('');
  const [otpSent, setOtpSent] = useState(false);
  const [mandatCure, setMandatCure] = useState(null);
  const [adminCni, setAdminCni] = useState(null);
  const [busy, setBusy] = useState(false);
  const [problems, setProblems] = useState({});
  const [failure, setFailure] = useState('');
  const [done, setDone] = useState(null);
  const [horsAnnuaire, setHorsAnnuaire] = useState(false);
  const [annuairePublicId, setAnnuairePublicId] = useState('');
  const busyRef = useRef(false);
  const formRef = useRef(null);
  const titleRef = useRef(null);
  const moved = useRef(false);

  const verified = Boolean(form.otpProof && form.adminUsername);

  const { data: doyennes = [], isLoading: loadingDoyennes, isError: doyennesError, refetch: refetchDoyennes } = useQuery({
    queryKey: ['doyennes', 'public'],
    queryFn: catalogueQuery('/doyennes'),
    staleTime: 10 * 60_000,
    select: (data) => (Array.isArray(data) ? data : []),
  });

  const { data: annuaire = [], isLoading: loadingAnnuaire } = useQuery({
    queryKey: ['annuaire', form.doyennePublicId],
    queryFn: catalogueQuery(`/paroisses/annuaire/${form.doyennePublicId}`),
    enabled: Boolean(form.doyennePublicId),
    staleTime: 10 * 60_000,
    select: (data) => (Array.isArray(data) ? data : []),
  });

  const {
    data: plans = [],
    isLoading: loadingPlans,
    isError: plansError,
    refetch: refetchPlans,
  } = useQuery({
    queryKey: ['plans-saas', 'public'],
    queryFn: catalogueQuery('/plans-saas/public'),
    staleTime: 5 * 60_000,
    select: (data) => (Array.isArray(data) ? data : []).map((plan) => ({
      value: plan.code,
      name: plan.nom,
      price: Number(plan.montantXof) || 0,
      months: Math.max(Number(plan.dureeMois) || 1, 1),
      featured: Boolean(plan.featured),
    })),
  });

  const doyenneOptions = useMemo(() => doyennes.map((d) => ({ value: d.publicId, label: d.nom })), [doyennes]);
  const annuaireOptions = useMemo(() => annuaire.map((p) => ({ value: p.publicId || p.nom, label: p.nom })), [annuaire]);
  const plan = plans.find((p) => p.value === form.planAbonnement) || plans.find((p) => p.featured) || plans[0] || null;

  useEffect(() => {
    if (!moved.current) return;
    window.scrollTo(0, 0);
    titleRef.current?.focus({ preventScroll: true });
  }, [step, done]);

  // Après un refus, la personne arrive directement sur le premier champ à corriger.
  useEffect(() => {
    if (Object.values(problems).some(Boolean)) formRef.current?.querySelector('[aria-invalid="true"]')?.focus();
  }, [problems]);

  function clear(...keys) {
    setFailure('');
    if (keys.some((key) => problems[key])) setProblems(Object.fromEntries(Object.entries(problems).filter(([key]) => !keys.includes(key))));
  }

  /** Changer le nom, l’e-mail ou la paroisse demande un nouveau code. */
  function change(values, resetsCode = false) {
    clear(...Object.keys(values));
    setForm((prev) => ({ ...prev, ...values, ...(resetsCode ? { otpProof: '', adminUsername: '' } : {}) }));
    if (resetsCode) {
      setOtpSent(false);
      setOtpCode('');
    }
  }

  function selectDoyenne(doyennePublicId) {
    setHorsAnnuaire(false);
    setAnnuairePublicId('');
    change({ doyennePublicId, nomParoisse: '', adresse: '' }, true);
  }

  function selectParoisse(value) {
    const entree = annuaire.find((p) => p.publicId === value || p.nom === value);
    setAnnuairePublicId(entree?.publicId || value || '');
    change({ nomParoisse: entree?.nom || value || '', adresse: (entree?.adresse || '').trim() }, true);
  }

  function writeByHand(byHand) {
    setHorsAnnuaire(byHand);
    setAnnuairePublicId('');
    change({ nomParoisse: '', adresse: '' }, true);
  }

  function problemsOf(current) {
    const found = {};
    if (current === 1) {
      if (!form.doyennePublicId) found.doyennePublicId = 'Choisissez le doyenné.';
      else if (form.nomParoisse.trim().length < 2) found.nomParoisse = horsAnnuaire ? 'Écrivez le nom de la paroisse.' : 'Choisissez la paroisse.';
      else if (form.adresse.trim().length < 5) found.adresse = 'Indiquez le quartier et la ville.';
      const phone = validateOptionalPhone(form.telephoneCountryIso, form.telephoneNational);
      if (!phone.ok) found.telephone = phone.message;
    }
    if (current === 2) {
      found.adminPrenom = form.adminPrenom.trim() ? personNameError(form.adminPrenom, 'Le prénom') : 'Écrivez votre prénom.';
      found.adminNom = form.adminNom.trim() ? personNameError(form.adminNom, 'Le nom') : 'Écrivez votre nom.';
      found.adminEmail = form.adminEmail.trim() ? emailError(form.adminEmail) : 'Écrivez votre adresse e-mail.';
      const phone = validateOptionalPhone(form.adminTelephoneCountryIso, form.adminTelephoneNational);
      if (!phone.ok) found.adminTelephone = phone.message;
    }
    if (current === 3) {
      found.mandatCure = fileProblem(mandatCure);
      found.adminCni = fileProblem(adminCni);
    }
    return Object.fromEntries(Object.entries(found).filter(([, text]) => text));
  }

  function go(target) {
    moved.current = true;
    setFailure('');
    setProblems({});
    setStep(target);
  }

  async function run(action, fallback) {
    if (busyRef.current) return;
    busyRef.current = true;
    setBusy(true);
    setFailure('');
    try {
      await action();
    } catch (error) {
      setFailure(error instanceof Error && error.message ? error.message : fallback);
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  }

  const sendCode = () => run(async () => {
    await inscriptionService.sendOtp(form.adminEmail.trim());
    setOtpCode('');
    setOtpSent(true);
  }, 'Le code n’a pas pu être envoyé. Réessayez.');

  const checkCode = () => run(async () => {
    const res = await inscriptionService.verifyOtp({
      email: form.adminEmail.trim(),
      code: otpCode.trim(),
      adminPrenom: form.adminPrenom.trim(),
      adminNom: form.adminNom.trim(),
      nomParoisse: form.nomParoisse.trim(),
    });
    setForm((prev) => ({ ...prev, otpProof: res.otpProof, adminUsername: res.adminUsername, adminEmail: res.email || prev.adminEmail }));
    go(3);
  }, 'Ce code n’est pas le bon. Vérifiez-le, ou demandez-en un autre.');

  const send = () => run(async () => {
    const res = await inscriptionService.soumettre({
      nomParoisse: form.nomParoisse.trim(),
      adresse: form.adresse.trim(),
      email: '',
      telephone: form.telephone || '',
      doyennePublicId: form.doyennePublicId,
      planAbonnement: plan.value,
      adminNom: form.adminNom.trim(),
      adminPrenom: form.adminPrenom.trim(),
      adminEmail: form.adminEmail.trim(),
      adminTelephone: form.adminTelephone || '',
      adminUsername: form.adminUsername,
      otpProof: form.otpProof,
      message: '',
      membres: [],
    }, mandatCure, adminCni);
    moved.current = true;
    setDone(res);
  }, 'Le dossier n’a pas pu être envoyé. Réessayez.');

  function onSubmit(event) {
    event.preventDefault();
    const found = problemsOf(step);
    if (step === 2 && otpSent && !verified && !Object.keys(found).length && otpCode.length < 4) {
      found.code = 'Écrivez le code reçu par e-mail.';
    }
    setProblems(found);
    if (Object.keys(found).length) return;
    if (step === 1) go(2);
    else if (step === 2) {
      if (verified) go(3);
      else if (otpSent) checkCode();
      else sendCode();
    } else if (plan) send();
  }

  if (done) {
    return (
      <div className="step-width page">
        <h1 ref={titleRef} tabIndex={-1}>Votre dossier est envoyé</h1>
        <p className="page-lead">{done.nomParoisse || form.nomParoisse}</p>
        <h2 className="register-next">Et maintenant ?</h2>
        <ol className="plain-steps">
          <li>L’équipe Missanye lit votre dossier.</li>
          <li>Vous recevez la réponse à <strong>{form.adminEmail}</strong>. S’il est accepté, le lien de paiement arrive à la même adresse.</li>
          <li>Une fois l’abonnement payé, vous vous connectez avec l’identifiant et le mot de passe déjà reçus par e-mail.</li>
        </ol>
        <Link className="btn btn-secondary" to="/">Retour à l’accueil</Link>
      </div>
    );
  }

  const last = step === 3;
  const button = last ? 'Envoyer le dossier' : step === 2 && !verified ? (otpSent ? 'Vérifier le code' : 'Recevoir mon code') : 'Continuer';

  return (
    <div className="step-width page register">
      <div className="register-progress">
        <p>Étape {step} sur 3</p>
        <div className="step-progress" aria-hidden="true"><span style={{ width: `${Math.round((step / 3) * 100)}%` }} /></div>
      </div>
      <h1 ref={titleRef} tabIndex={-1}>{TITLES[step - 1]}</h1>
      {step === 1 ? <p className="page-lead">Rien à payer maintenant : nous lisons d’abord votre dossier.</p> : null}
      {step === 2 ? <p className="page-lead">Vous serez le premier administrateur de la paroisse.</p> : null}
      {last ? <p className="page-lead">{form.nomParoisse}, par {form.adminPrenom} {form.adminNom}</p> : null}

      <form ref={formRef} className="register-form" onSubmit={onSubmit} noValidate>
        {step === 1 ? (
          <>
            {doyennesError ? <LoadState what="les doyennés" onRetry={refetchDoyennes} /> : (
              <div className="form-field">
                <label htmlFor="reg-doyenne">Doyenné</label>
                <AppSelect
                  id="reg-doyenne"
                  required
                  searchable={doyenneOptions.length > 6}
                  searchPlaceholder="Rechercher un doyenné"
                  placeholder={loadingDoyennes ? 'Chargement…' : 'Choisir'}
                  value={form.doyennePublicId}
                  options={doyenneOptions}
                  disabled={loadingDoyennes}
                  aria-invalid={Boolean(problems.doyennePublicId)}
                  aria-describedby={problems.doyennePublicId ? 'reg-doyenne-erreur' : undefined}
                  onChange={selectDoyenne}
                />
                <Problem id="reg-doyenne-erreur" text={problems.doyennePublicId} />
              </div>
            )}
            {form.doyennePublicId ? (
              <>
                <div className="form-field">
                  <label htmlFor="reg-paroisse">{horsAnnuaire ? 'Nom de la paroisse' : 'Paroisse'}</label>
                  {horsAnnuaire ? (
                    <AppInput
                      id="reg-paroisse"
                      maxLength={100}
                      value={form.nomParoisse}
                      aria-invalid={Boolean(problems.nomParoisse)}
                      aria-describedby={problems.nomParoisse ? 'reg-paroisse-erreur' : undefined}
                      onChange={(e) => change({ nomParoisse: e.target.value }, true)}
                    />
                  ) : (
                    <AppSelect
                      id="reg-paroisse"
                      required
                      searchable
                      searchPlaceholder="Nom de la paroisse"
                      placeholder={loadingAnnuaire ? 'Chargement…' : 'Choisir'}
                      value={annuairePublicId}
                      options={annuaireOptions}
                      disabled={loadingAnnuaire}
                      aria-invalid={Boolean(problems.nomParoisse)}
                      aria-describedby={problems.nomParoisse ? 'reg-paroisse-erreur' : undefined}
                      onChange={selectParoisse}
                    />
                  )}
                  <Problem id="reg-paroisse-erreur" text={problems.nomParoisse} />
                  <button type="button" className="link-button" onClick={() => writeByHand(!horsAnnuaire)}>
                    {horsAnnuaire ? 'Choisir dans la liste' : 'Elle n’est pas dans la liste'}
                  </button>
                </div>
                {form.nomParoisse || horsAnnuaire ? (
                  <div className="form-field">
                    <label htmlFor="reg-adresse">Adresse</label>
                    <AppInput
                      id="reg-adresse"
                      maxLength={200}
                      autoComplete="street-address"
                      value={form.adresse}
                      aria-invalid={Boolean(problems.adresse)}
                      aria-describedby={`reg-adresse-aide${problems.adresse ? ' reg-adresse-erreur' : ''}`}
                      onChange={(e) => change({ adresse: e.target.value })}
                    />
                    <Problem id="reg-adresse-erreur" text={problems.adresse} />
                    <small id="reg-adresse-aide" className="muted">Le quartier et la ville suffisent.</small>
                  </div>
                ) : null}
              </>
            ) : null}
            <div className="form-field">
              <label htmlFor="reg-tel-national">Téléphone du secrétariat <span className="optional">(facultatif)</span></label>
              <PhoneField
                id="reg-tel"
                countryIso={form.telephoneCountryIso}
                national={form.telephoneNational}
                problem={problems.telephone}
                onChange={({ countryIso, national, e164 }) => change({ telephoneCountryIso: countryIso, telephoneNational: national, telephone: e164 })}
              />
            </div>
          </>
        ) : null}

        {step === 2 ? (
          <>
            <div className="register-names">
              {[['adminPrenom', 'Prénom', 'given-name'], ['adminNom', 'Nom', 'family-name']].map(([key, label, autoComplete]) => (
                <div className="form-field" key={key}>
                  <label htmlFor={`reg-${key}`}>{label}</label>
                  <AppInput
                    id={`reg-${key}`}
                    maxLength={80}
                    autoComplete={autoComplete}
                    value={form[key]}
                    aria-invalid={Boolean(problems[key])}
                    aria-describedby={problems[key] ? `reg-${key}-erreur` : undefined}
                    onChange={(e) => change({ [key]: sanitizePersonNameInput(e.target.value) }, true)}
                  />
                  <Problem id={`reg-${key}-erreur`} text={problems[key]} />
                </div>
              ))}
            </div>
            <div className="form-field">
              <label htmlFor="reg-admin-tel-national">Téléphone <span className="optional">(facultatif)</span></label>
              <PhoneField
                id="reg-admin-tel"
                countryIso={form.adminTelephoneCountryIso}
                national={form.adminTelephoneNational}
                problem={problems.adminTelephone}
                onChange={({ countryIso, national, e164 }) => change({ adminTelephoneCountryIso: countryIso, adminTelephoneNational: national, adminTelephone: e164 })}
              />
            </div>
            <EmailInput
              id="reg-admin-email"
              label="Votre e-mail"
              value={form.adminEmail}
              problem={problems.adminEmail}
              onChange={(value) => change({ adminEmail: value }, true)}
              hint={otpSent || verified ? '' : 'Un code y est envoyé. Vous vous connecterez ensuite avec cette adresse.'}
            />
            {otpSent && !verified ? (
              <div className="form-field">
                <label htmlFor="reg-code">Code reçu par e-mail</label>
                <AppInput
                  id="reg-code"
                  className="register-code"
                  autoFocus
                  inputMode="numeric"
                  autoComplete="one-time-code"
                  maxLength={8}
                  value={otpCode}
                  aria-invalid={Boolean(problems.code)}
                  aria-describedby={`reg-code-aide${problems.code ? ' reg-code-erreur' : ''}`}
                  onChange={(e) => { clear('code'); setOtpCode(e.target.value.replace(/\D/g, '')); }}
                />
                <Problem id="reg-code-erreur" text={problems.code} />
                <small id="reg-code-aide" className="muted">Envoyé à {form.adminEmail.trim()}. Regardez aussi les courriers indésirables.</small>
                <button type="button" className="link-button" disabled={busy} onClick={sendCode}>Renvoyer le code</button>
              </div>
            ) : null}
            {verified ? <p className="notice" role="status">Adresse vérifiée. Votre identifiant est <strong>{form.adminUsername}</strong>, et votre mot de passe est arrivé par e-mail.</p> : null}
          </>
        ) : null}

        {last ? (
          <>
            <div className="register-documents">
              <DocumentField id="reg-mandat" label="Mandat du curé" file={mandatCure} problem={problems.mandatCure} onChange={(file) => { clear('mandatCure'); setMandatCure(file); }} />
              <DocumentField id="reg-cni" label="Votre pièce d’identité" file={adminCni} problem={problems.adminCni} onChange={(file) => { clear('adminCni'); setAdminCni(file); }} />
              <p className="muted">Une photo nette ou un PDF, 5 Mo au plus.</p>
            </div>
            {loadingPlans || plansError ? <LoadState loading={loadingPlans} what="les abonnements" onRetry={refetchPlans} /> : plan ? (
              <fieldset className="choice-list">
                <legend className="step-subtitle">Abonnement</legend>
                {plans.map((item) => (
                  <label key={item.value} className="choice">
                    <input type="radio" name="formule" checked={item.value === plan.value} onChange={() => change({ planAbonnement: item.value })} />
                    <span>{item.name}<small>{durationLabel(item.months)}{item.months > 1 ? `, soit ${formatCurrency(Math.round(item.price / item.months))} par mois` : ''}</small></span>
                    <strong className="choice-price">{formatCurrency(item.price)}</strong>
                  </label>
                ))}
              </fieldset>
            ) : <p role="alert">Aucun abonnement n’est proposé pour le moment. Réessayez plus tard.</p>}
            <p className="muted">Vous paierez seulement si votre dossier est accepté.</p>
          </>
        ) : null}

        {failure ? <p className="field-error" role="alert">{failure}</p> : null}

        <div className="register-actions">
          <AppButton type="submit" loading={busy} disabled={last && !plan}>{button}</AppButton>
          {step > 1 ? <button type="button" className="link-button" disabled={busy} onClick={() => go(step - 1)}>Étape précédente</button> : null}
        </div>
      </form>
    </div>
  );
}
