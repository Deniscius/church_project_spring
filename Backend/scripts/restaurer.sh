#!/usr/bin/env bash
# Remet une sauvegarde dans une base VIDE. Refuse d’écrire par-dessus une base déjà remplie.
#   PGURL='postgresql://…?sslmode=require' SAUVEGARDE_PHRASE='…' ./restaurer.sh missanye-….dump.enc
set -euo pipefail
umask 077
: "${PGURL:?Donnez l’adresse de la base vide (compte propriétaire) dans PGURL}"
: "${SAUVEGARDE_PHRASE:?Donnez la phrase secrète dans SAUVEGARDE_PHRASE}"
export SAUVEGARDE_PHRASE
fichier=${1:?Donnez le fichier de sauvegarde}
if [ "$(psql "$PGURL" -XAtc "SELECT count(*) FROM pg_tables WHERE schemaname='public'")" != 0 ]; then
  echo "Cette base contient déjà des tables : rien n’a été fait. Créez une base vide." >&2
  exit 1
fi
clair=$(mktemp)
trap 'rm -f "$clair"' EXIT
openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -pass env:SAUVEGARDE_PHRASE -in "$fichier" -out "$clair"
# Les droits du compte missanye_runtime sont dans la sauvegarde : il doit exister avant.
droits=()
if [ "$(psql "$PGURL" -XAtc "SELECT count(*) FROM pg_roles WHERE rolname='missanye_runtime'")" = 0 ]; then
  echo "Le compte missanye_runtime n’existe pas ici : passez ensuite configure_runtime_role.sql." >&2
  droits=(--no-privileges)
fi
pg_restore --no-owner ${droits[@]+"${droits[@]}"} --single-transaction --exit-on-error --dbname="$PGURL" "$clair"
psql "$PGURL" -X -c "SELECT (SELECT count(*) FROM paroisse) AS paroisses,(SELECT count(*) FROM demande) AS demandes,
  (SELECT count(*) FROM facture) AS factures,(SELECT max(version::int) FROM flyway_schema_history WHERE version ~ '^[0-9]+\$') AS version_base"
