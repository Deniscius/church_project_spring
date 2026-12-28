# Les mots de Missanye

Vouvoiement partout. Phrases courtes, voix active, un mot par notion. Écrire comme le secrétariat parle au guichet. Test : lire la phrase à voix haute à quelqu'un qui n'a jamais vu le site.

## Mots interdits à l'écran

| Ne pas écrire | Écrire |
|---|---|
| webhook, API, HTTP 503, synchronisation | « Nous vérifions votre paiement… » |
| en session (« Aucune demande en session ») | « Nous n'avons pas retrouvé votre demande. Saisissez votre code de suivi. » |
| code OTP | « code à 6 chiffres reçu par e-mail » |
| tenant | paroisse |
| SaaS, plan SaaS, pipeline | abonnement, formule, étapes d'inscription |
| Dashboard, tableau de bord | Aujourd’hui |
| Liste paginée des demandes | (supprimer) |
| Mode de paiement, sans contexte | « Comment voulez-vous payer ? » |
| Total débité, frais SasPay compris | « Total à payer », ou « … F CFA, frais compris » |
| Sous-total quand les frais SasPay sont inconnus (carte) | « Total avant frais bancaires » + une phrase d'explication |
| Erreur, Champ invalide | ce qui ne va pas et comment le corriger |

Les termes d'Église (intention, triduum, neuvaine, trentaine) sont justes : les garder, avec une explication courte (« Neuvaine : 9 messes »). `getForfaitDureeLabel` ne donne que le nom.

## Statuts

Ne jamais afficher un code (`EN_ATTENTE`). Source : `utils/statusMapper.js`. `AppBadge` traduit les codes connus ; pour un paiement, passer `label={paymentStatusLabel(…)}`, car `EN_ATTENTE` y signifie « Paiement en cours ».

| Code | Paiement | Demande et validation |
|---|---|---|
| `NON_PAYE` | Non payée | |
| `EN_ATTENTE` | Paiement en cours | En attente |
| `PAYE` / `ECHOUE` | Payée / Échouée | |
| `VALIDEE` / `REJETEE` | | Validée / Rejetée |
| `ANNULEE` / `TERMINEE` | | Annulée / Terminée |

Une messe ordinaire est validée automatiquement au dépôt, même non payée : « Validée » ne veut pas dire « payée ».

Pour le fidèle, un statut seul ne suffit pas. Ajouter la suite : « En attente : la paroisse va examiner votre demande. »

## Modèles de messages

- **Erreur de saisie** : « Il manque un chiffre : un numéro togolais en compte 8. »
- **Réseau** : « La connexion a été interrompue. Vos réponses sont conservées. » + *Réessayer*. Ne le promettre que si c'est vrai.
- **Paiement incertain** : « Nous vérifions votre paiement. Ne payez pas une deuxième fois. Cela peut prendre quelques minutes. »
- **Paiement échoué** : « Le paiement n'a pas abouti. Votre demande est toujours enregistrée. » + *Réessayer*. Ne pas affirmer qu'aucun montant n'a été débité si l'API ne le confirme pas.
- **Vide** : « Aucune demande aujourd'hui. Les nouvelles apparaîtront ici. »
- **Confirmation** : titre « Refuser cette demande ? », texte avec le nom et la conséquence, boutons « Refuser la demande » / « Garder ».
- **Succès** : « Votre demande est enregistrée. » puis la prochaine étape.

Boutons : verbe + objet, 2 à 4 mots. Le même geste porte le même mot partout.
