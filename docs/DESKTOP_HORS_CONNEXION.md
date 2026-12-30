# Demandes, validation et reçus sur le poste

## Activation et connexion

Lors de la première activation avec Internet, un utilisateur se connecte avec
son compte habituel et choisit une paroisse à laquelle il a accès. Un compte
local ne voit que ses paroisses autorisées ; les comptes globaux utilisent les
accès accordés par le backend. Le rattachement reste mémorisé pour les connexions
suivantes. Le développeur peut également fournir un profil préconfiguré dans
l'installateur. Les comptes, rôles et accès restent administrés sur le web.

Une première préparation en ligne est requise pour les identités et le catalogue.
Les ouvertures suivantes suivent le mécanisme Windows DPAPI décrit dans
[DESKTOP_PAROISSE.md](DESKTOP_PAROISSE.md). L'écran normal reste un formulaire
identifiant / mot de passe.

## Parcours métier sans Internet

1. Remplir la demande et choisir **Enregistrer et encaisser**, ou finaliser un
   brouillon depuis Brouillons et envois. Les champs, le forfait, son montant et le
   nombre de dates sont vérifiés à partir des informations disponibles sur le
   poste. L'écriture de la demande complète intervient après ces contrôles.
2. La demande apparaît immédiatement dans la liste, avec sa référence stable
   `MSL-<UUID>`. L’utilisateur voit une demande enregistrée dans son espace paroissial.
3. Un forfait normal possède la validation automatique prévue par le modèle
   métier. Une demande spéciale attend une décision d'un utilisateur disposant
   de `demand:validate`. Une adresse e-mail est requise pour ce type de demande.
4. L'utilisateur disposant de `payment:manage` peut enregistrer les espèces
   après la validation. Cet enregistrement est durable et interdit un deuxième
   encaissement local de la même demande.
5. Avec `invoice:read` ou `receipt:manage`, le reçu PDF est généré sur le poste.
   Il reprend le modèle web : une page A4 avec ORIGINAL et DUPLICATA, ligne de
   découpe, identité de la paroisse, code de suivi, montant, dépôt, intention,
   célébrations, demandeur et paiement. Les espèces réellement reçues sont
   indiquées comme payées. Sans encaissement ni paiement confirmé, le reçu indique
   « Non payée ». Aucune mention du réseau ou de la transmission n’est imprimée.
   L’export utilise toujours les données du poste, sans attendre un téléchargement
   réseau, avec ou sans Internet. Les polices sont embarquées pour conserver
   les accents sur Windows.

   L’identité et le logo paroissiaux sont chargés pendant la préparation via
   `GET /desktop/paroisses/{id}/receipt-branding`, sous contrôle des permissions
   et de l’accès à la paroisse, puis conservés dans le catalogue chiffré. Aucun
   RIB ni paramètre de connexion n’est inclus. Sur un ancien backend sans cet
   endpoint, le reçu conserve le nom paroissial disponible ; actualiser les
   données après mise à jour pour récupérer la personnalisation complète.

Les décisions et espèces peuvent aussi être enregistrées pour une demande
serveur déjà chargée. Un encaissement dépendant d'une validation locale attend
la confirmation de cette validation avant son envoi. Les reçus et journaux
locaux restent chiffrés dans le coffre ; le PDF exporté est un document ordinaire.
Une réimpression du même état reprend les mêmes octets conservés, même après
redémarrage. Les versions antérieures des PDF restent dans le cache chiffré.

Le paiement par un prestataire en ligne nécessite Internet. Les places, tarifs,
délais et règles centrales sont revérifiés à la transmission ; le poste ne peut
pas réserver une disponibilité partagée pendant qu'il est isolé.

## Synchronisation et confirmation

La file transmet d'abord la création, ensuite la décision éventuelle, puis les
espèces. Chaque opération possède un UUID conservé après coupure ou reprise.
Les commandes dépendantes attendent une réponse valide de leur parent. Le
contenu envoyé est figé avant la première tentative, y compris l'identifiant et
la version serveur utilisés pour une mutation : une réponse perdue ne produit
pas une nouvelle demande, une nouvelle décision ou un second encaissement.

Pour une session ouverte grâce à l'identité préparée, le mot de passe saisi reste
seulement en mémoire le temps de rétablir une session auprès de l'API. Il est
ensuite effacé, ainsi qu'à la déconnexion ou fermeture. Le minuteur tente la
reconnexion avec temporisation. Dans l’espace paroissial, les commandes d’envoi
et le choix d’envoi automatique sont masqués : l’envoi reste automatique selon
les permissions. **Actualiser** permet aussi une reprise immédiate. Une identité
déjà préparée bénéficie d’un délai réseau court à la connexion pour éviter une
longue attente en cas d’indisponibilité ; les vérifications d’identité, de durée
de validité du cache et de révocation restent appliquées. Si l'authentification ou les accès sont refusés,
une nouvelle connexion de l'utilisateur est nécessaire. Une saisie en cours
n'est pas réinitialisée lors de la reconnexion. Les attentes réseau et la
transmission s'exécutent en arrière-plan et laissent les formulaires disponibles.

Les messages de bienvenue, de demande et d’encaissement restent les mêmes,
avec ou sans Internet. Les formulaires et tableaux métier n’affichent pas de
badge « hors connexion » ou « poste ». Les états techniques et erreurs restent
conservés dans le journal ; les rejets nécessitant une action restent visibles
comme « À rapprocher ». La connexion réseau ne conditionne pas l’attestation des
espèces physiquement reçues.

Les permissions fraîches du serveur sont appliquées avant la reprise. Les
utilisateurs en consultation ne voient pas les actions d'écriture, de caisse
ou de transmission. L'API vérifie à nouveau chaque commande et ne fait pas
confiance à une validation ou un montant déclarés uniquement par le client.

Une réponse 403 bloque la commande ; un rejet métier la conserve comme à
rapprocher. Les commandes dépendantes ne passent pas avant une opération
rejetée ou bloquée. Les espèces réellement enregistrées ne sont ni annulées ni
considérées comme confirmées par ce rejet. Une demande liée à des espèces et
l'enregistrement de celles-ci ne peuvent être archivés ou remplacés pour faire
disparaître cette situation : elle exige un rapprochement par la paroisse.

## Code remis au fidèle

La référence locale reprend l'UUID de la création, indépendamment du poste qui
la produit. Le backend l'associe au code officiel dans la même transaction que
la demande et le résultat d'idempotence. Les recherches publiques de demande,
de facture et de reçu acceptent cette référence après transmission. Avant que
le service ait reçu la demande, le suivi n'existe que sur le poste concerné.
Le numéro affiché pour une demande locale demeure sa référence initiale.

Une ancienne réponse desktop sans alias est complétée lors d'une reprise après
mise à jour du backend. Le nouveau client refuse d'acquitter une création locale
si le service ne confirme pas l'alias attendu ; il conserve l'opération et ses
dépendances plutôt que de perdre le suivi du document remis au fidèle.

## Déploiement

**Mettre à jour le backend en premier**, avec la migration Flyway
`V32__desktop_tracking_reference.sql`, puis installer la nouvelle version desktop.
Les demandes et codes officiels existants restent accessibles.

Les tests couvrent la création locale, la décision, le reçu, le redémarrage,
les droits insuffisants, une réponse perdue, les dépendances, le rejet d'un
créneau et la reprise depuis une ancienne réponse. Le parcours réel avec Spring
Boot, PostgreSQL et HTTPS crée le document local avant transmission, synchronise
les espèces et vérifie ensuite le suivi et le reçu officiels via la référence
initiale. Les captures et un PDF de démonstration sont publiés dans l'artefact
`Missanye-Interface-Previews` du workflow Windows.

## Plusieurs postes

Ces changements concernent le travail autonome de chaque poste. Les demandes
non encore transmises sont partagées entre comptes autorisés sur le même poste
via le [journal de la paroisse](DESKTOP_JOURNAL_PAROISSE.md). Elles ne deviennent
pas visibles sur un autre ordinateur par simple génération d’un reçu. Le relais réseau
local évoqué pour partager ces opérations pendant une coupure Internet reste
à implémenter ; il devra conserver les mêmes UUID et les mêmes contrôles d'accès.

## Dépannage d’une connexion indisponible

Les erreurs HTTP 500, 502, 503 et 504 permettent de rouvrir un espace déjà
préparé uniquement si l’identité locale reste valide, non révoquée et si le mot
de passe correspond. Un refus 401 ou 403 ne déclenche jamais cette reprise ;
un refus de connexion avec le mot de passe préparé révoque cette identité.

Si le serveur accepte les identifiants et les accès mais échoue ensuite pendant
le chargement des données, un catalogue et une liste de demandes déjà complets
peuvent être réutilisés. Les droits fraîchement vérifiés sont appliqués, aucune
réponse partielle ne remplace le cache, et les brouillons restent conservés.
La première utilisation nécessite toujours un backend opérationnel ; elle ne
crée pas d’identité locale si la préparation échoue.

Pour diagnostiquer Render, refaire une tentative et consulter les logs du backend
à la même heure. Le desktop distingue maintenant les identifiants acceptés suivis
d’une préparation impossible et précise le statut HTTP des erreurs serveur, sans
exposer de secrets ni de traces internes. Vérifier également `/actuator/health`.
Ne pas supprimer le coffre ou les fichiers DPAPI pour tenter de réparer une erreur
Neon/Flyway : cela risquerait de rendre le travail local inaccessible.

## Clôture de caisse

La caisse se clôture avec une connexion. Le poste refuse tant qu’un encaissement en
espèces de la même personne est en attente ou bloqué. Un encaissement refusé par le
serveur ne bloque pas : la fenêtre de comptage demande de mettre cet argent de côté.
Le serveur revérifie le total attendu au moment de la clôture.
