---
name: missanye-simplicity
description: Expert UI/UX du site Missanye (Frontend/church-frontend) — rend chaque écran compréhensible du premier coup par un fidèle peu à l'aise avec le numérique, un secrétariat de paroisse ou un curé. À utiliser dès qu'on touche à l'interface de ce dépôt - créer, modifier, simplifier, auditer ou relire une page, un formulaire, un parcours (demande, suivi, paiement, inscription, admin), un texte affiché, un message d'erreur, un menu, le mobile, l'accessibilité ou le design - même si la demande ne dit pas « UX » (« c'est compliqué », « les gens sont perdus », « rends ça plus joli », « ajoute un champ »). Contient les règles, les composants à réutiliser, le vocabulaire et un script qui mesure les vraies pages. Ne concerne ni le backend, ni l'application Desktop JavaFX.
---

# Missanye : simple pour tout le monde

**Le test de réussite :** une personne de 65 ans, sur un petit téléphone Android, en plein soleil, avec un réseau lent, dépose et paie son intention de messe sans appeler le secrétariat. Quand deux solutions s'opposent, choisir celle qui l'aide, elle.

## Pour qui

| Personne | Situation | Ce qui compte |
|---|---|---|
| Fidèle | Vient rarement, sur mobile, souvent dans un moment important (deuil, action de grâce). Sans compte. | Savoir quoi faire maintenant, combien ça coûte, si c'est bien enregistré |
| Secrétaire | Toute la journée, souvent interrompue, quelqu'un attend au guichet | Retrouver une demande et encaisser en quelques secondes |
| Curé | Passages courts, souvent sur mobile | Voir ce qui attend sa décision, la feuille du jour |
| Comptable, plateforme | Moins fréquent, chiffres sensibles | Exactitude, traçabilité, confirmation avant tout acte définitif |

Un écran sert **une** personne et **une** tâche. Si on ne peut pas dire laquelle en une phrase, c'est le premier problème à régler.

## Méthode

1. **Cadrer.** Nommer la personne, la tâche et l'écran. Lire la page et ses composants avant de proposer. Selon le besoin, lire :
   - `references/composants.md` avant d'écrire du JSX ou du CSS ;
   - `references/vocabulaire.md` avant d'écrire un texte visible ;
   - `references/parcours.md` pour un parcours, un écran admin ou une règle métier ;
   - `references/etat-des-lieux.md` pour un audit ou pour choisir quoi améliorer.
2. **Mesurer avant**, sur les écrans concernés (voir plus bas), puis **regarder les captures** : le script ne voit ni la confusion, ni la laideur, ni un texte trompeur.
3. **Simplifier dans cet ordre**, car supprimer aide plus que décorer :
   1. *Supprimer* : ce champ, ce texte, cette étape sont-ils indispensables à la tâche ?
   2. *Deviner* : pré-remplir, retenir, proposer un choix par défaut sûr.
   3. *Regrouper ou différer* : le rare derrière « Plus d'options ».
   4. *Clarifier* : le mot juste, l'ordre naturel, une action dominante.
   5. *Embellir* : espace, alignement, hiérarchie. En dernier.
4. **Mesurer après**, puis lancer `npm run lint` et `npm run build`. Annoncer l'avant/après avec les chiffres et une capture.

Pour un audit, rendre la liste priorisée et attendre l'accord avant de changer un *parcours*. Pour une correction demandée, la faire directement.

## Règles

### Un écran se comprend en 5 secondes
- Un seul titre `h1` qui dit ce qu'on y fait, et **une seule** action principale (`btn-primary`) dans le contenu.
- Le bouton annonce son résultat : « Payer 2 100 F CFA », pas « Valider ».
- Sur mobile, la première action ou le premier champ est visible sans défiler. Tout texte d'introduction placé avant se justifie ou s'enlève.
- Une même information n'apparaît qu'une fois par écran.
- Au-delà de 7 choix environ : recherche, regroupement ou étapes.

### Formulaires
- Demander le minimum. Chaque nouveau champ obligatoire fait perdre des demandes ; vérifier que le backend l'exige vraiment.
- Libellé toujours visible, relié au champ. Le placeholder n'est qu'un exemple, et cet exemple doit être vrai (`MS-…` pour un code de suivi).
- Bon clavier et remplissage automatique : `type`, `inputMode`, `autoComplete`.
- Signaler l'erreur **sous le champ**, à la sortie du champ et non à chaque frappe. À l'envoi, amener au premier champ fautif. Une erreur dit quoi faire, et ne vide jamais la saisie.
- Ne pas griser un bouton sans dire pourquoi : le laisser actif et expliquer au clic ce qui manque.
- Ne pas redemander une information déjà donnée.

### Toujours savoir où on en est
- Chaque appel réseau a ses quatre états : chargement, vide, erreur avec « Réessayer », succès. Un état vide dit pourquoi et propose la suite.
- Après une action importante, confirmation durable à l'écran. Un toast disparaît : jamais seul pour une erreur, un code de suivi ou un paiement.
- Bloquer le double envoi (`loading` de `AppButton`).

### Argent et actions définitives
- Montant total et frais visibles **avant** d'engager ; si un frais n'est connu que chez SasPay, le dire.
- Payé / en cours / échoué, sans ambiguïté. En cas de doute : « Ne payez pas une deuxième fois », avec la marche à suivre.
- Ce qui est irréversible se confirme par `AppDialog`, qui nomme l'objet et la conséquence ; le bouton reprend le verbe. Ce qui est réversible ne se confirme pas : proposer plutôt d'annuler.

### Mobile d'abord
- Concevoir à 360 px, vérifier à 320 px (zoom et petits écrans), puis élargir.
- Cibles de 44 px minimum, champs à 16 px minimum (en dessous, l'iPhone zoome tout seul).
- Barres fixes : 25 % de la hauteur au plus en tout, pleine largeur, et elles ne cachent jamais le champ actif, clavier ouvert compris.

### Accessible (WCAG 2.2 niveau AA)
- Contraste de 4,5:1 (3:1 pour le grand texte), en thème clair **et** sombre.
- Jamais la couleur seule : un statut a toujours un mot.
- Tout au clavier, focus visible et non masqué ; nom accessible sur chaque bouton à icône ; `aria-live` pour ce qui change sans rechargement.
- Animations brèves, coupées par `prefers-reduced-motion`.

### Beau, donc calme
- L'identité existe : bleu nuit, touche dorée, surfaces claires. La respecter, sans nouvelle couleur, ombre ou police.
- La hiérarchie vient de la taille, de la graisse et de l'espace. Aligner ; espacer davantage entre les groupes qu'à l'intérieur.
- L'or attire l'œil : le réserver à l'accent, jamais à un petit texte sur fond clair (contraste insuffisant).
- Ton sobre et chaleureux. Pas d'humour, de confettis ou d'emoji : la demande concerne peut-être un défunt.

## Limites à ne pas franchir

- Ne pas affaiblir une règle métier, une permission, un consentement ou une vérification pour gagner une étape. Si une règle backend complique l'écran, l'expliquer et poser la question.
- Ne jamais mettre un code de suivi ou de paiement dans l'URL (`utils/sensitiveNav.js`).
- Ne pas ajouter de bibliothèque d'interface sans accord : le poids compte sur réseau lent.
- Ne pas inventer de chiffres, de témoignages ou de promesses de délai.

## Mesurer

Depuis `Frontend/church-frontend`, lancer `npm run dev -- --host 127.0.0.1` en arrière-plan, puis depuis la racine du dépôt :

```bash
node .claude/skills/missanye-simplicity/scripts/ux_check.mjs --out /tmp/ux-avant --only demande,paiement
```

Sans `--only`, il couvre 19 écrans en environ 30 s. Il simule toute l'API : ni backend, ni compte, ni paiement réel. Il produit `rapport.md` et, par écran et par vue (mobile clair, mobile sombre, ordinateur), une capture `--ecran.png` (ce que la personne voit) et une capture de la page entière, où les barres collantes sont mal placées.

Pour un écran absent, ajouter une ligne à `SCREENS` et, si besoin, une réponse dans `mock()`. Lire une alerte comme une question : corriger la cause, jamais contourner la règle. Le contraste sur dégradé ou image n'est pas mesuré ; le vérifier à l'œil. Si le script ne peut pas tourner, le dire et ne pas annoncer de résultat mesuré.

## Rendre un audit

Commencer par le verdict en deux phrases, puis les 3 corrections à faire en premier, puis :

| # | Écran | Ce que vit la personne | Correction (fichier) | Impact | Effort |
|---|---|---|---|---|---|

- **Bloquant** : la tâche échoue, ou l'argent ou l'état est mal compris. **Majeur** : hésitation, erreur probable, exclusion. **Mineur** : gêne.
- Trier par impact, puis par effort croissant. Dix constats utiles valent mieux que cinquante.
- Distinguer ce qui est **mesuré**, **vu** sur capture et **supposé**. Une supposition se vérifie avec 5 vrais utilisateurs : proposer la tâche à leur faire faire.
