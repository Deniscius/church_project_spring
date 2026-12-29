# Sauvegarder et restaurer la base

La base est chez Neon. Neon permet de revenir quelques heures en arrière, selon l'offre : c'est utile après une fausse manœuvre, mais cela disparaît avec le compte. Une copie gardée ailleurs reste donc nécessaire.

## Ce qu'il faut

- `pg_dump`, `pg_restore`, `psql` et `openssl`. La version de `pg_dump` doit être au moins celle du serveur (`SELECT version();`).
- L'adresse de connexion **directe** (sans `-pooler`) du compte propriétaire. Le compte `missanye_runtime` ne voit pas toutes les paroisses : il ne convient pas.
- Une phrase secrète, gardée dans un gestionnaire de mots de passe. **Sans elle, la sauvegarde est illisible.**

La base contient des noms, des téléphones et des intentions. Ne jamais mettre une sauvegarde dans le dépôt, qui est public, ni dans les fichiers d'une tâche GitHub.

## Sauvegarder, chaque semaine et avant chaque mise en ligne

```sh
read -rs PGURL; read -rs SAUVEGARDE_PHRASE; export PGURL SAUVEGARDE_PHRASE
Backend/scripts/sauvegarder.sh ~/sauvegardes-missanye
```

Le fichier est chiffré, puis relu avant d'être gardé. En copier un exemplaire sur un second support. Garder les quatre dernières semaines et une copie par mois.

## Restaurer

1. Créer une base **vide** chez Neon (nouvelle branche ou nouveau projet).
2. Créer le compte `missanye_runtime` s'il n'existe pas (voir [les deux identités](database-isolation-and-audit.md)).
3. Remettre la sauvegarde. Le script refuse une base qui contient déjà des tables.

   ```sh
   Backend/scripts/restaurer.sh ~/sauvegardes-missanye/missanye-….dump.enc
   ```

4. Comparer les nombres affichés avec ceux attendus.
5. Repasser `configure_runtime_role.sql`, puis changer `SPRING_DATASOURCE_URL` sur Render et redéployer.
6. Vérifier : connexion d'un responsable, une demande existante, un reçu.
7. Demander à SasPay la liste des paiements faits depuis la sauvegarde : ils n'y sont pas.

Garder l'ancienne base tant que ces vérifications ne sont pas finies.

## S'exercer

Une sauvegarde jamais restaurée n'est pas une sauvegarde. Refaire les étapes 1 à 4 dans une base d'essai tous les trois mois, noter la date et la durée ici, puis supprimer la base d'essai.

| Date | Base d'essai | Résultat |
|---|---|---|
| 29 décembre 2026 | PostgreSQL 16 local, données fictives | Demandes, factures, index et règles d'accès identiques |
