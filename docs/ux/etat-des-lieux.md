# État des lieux du 24 décembre 2026

Mesuré par `Frontend/church-frontend/scripts/ux_check.mjs` (19 écrans × 3 vues, API simulée) et relu sur captures, au commit `127e8a5`. Les défauts du parcours fidèle (barre mobile, résumé, statuts, retour de paiement, toast, exemple de code) puis ceux de l'administration et des pages publiques (57 écrans mesurés avec le vrai serveur) ont été corrigés depuis et retirés de la liste. **Vérifier que le défaut existe encore avant d'agir**, et retirer la ligne une fois corrigé.

## À corriger en premier

| # | Écran | Ce que vit la personne | Où | Impact | Effort |
|---|---|---|---|---|---|
| 1 | Planning, quêtes, vie pastorale | Un compte paroisse reçoit « 403 » dès qu'il **modifie** (publier, annuler, affecter, corriger un comptage) : `PUT` et `DELETE /paroisses/**` sont réservés à la plateforme, y compris sur les sous-chemins. Règle d'accès : demander l'accord avant de changer | `SecurityConfig.java` | Bloquant | S |
| 2 | Toutes les demandes (plateforme) | La recherche ne porte que sur la page affichée | API paginée à filtrer côté serveur | Majeur | M |

## Ensuite
- Demandes et paiements : avec un filtre, le site charge jusqu'à 2 000 demandes puis filtre dans le navigateur (`useParishDemandesAll`). Un filtre côté serveur serait plus léger.
- Mobile : pastilles d'intention, d'horaire et de jour entre 31 et 38 px, bouton « Voir » du mot de passe à 25 px.
- Paroisses : colonnes e-mail et téléphone presque toujours vides.

## Déjà bien, à préserver
Dépôt sans compte, trois étapes, brouillon conservé, suivi par téléphone, thème sombre, lien d'évitement, focus visible, dialogue accessible, aucun débordement horizontal à 360 px.
