#!/usr/bin/env bash
# Copie complète de la base, chiffrée, à garder hors de Neon et hors du dépôt (il est public).
# À lancer avec le compte propriétaire : le compte missanye_runtime ne voit pas toutes les paroisses.
#   PGURL='postgresql://…?sslmode=require' SAUVEGARDE_PHRASE='…' ./sauvegarder.sh /dossier/de/sauvegarde
set -euo pipefail
umask 077
: "${PGURL:?Donnez l’adresse de la base (compte propriétaire) dans PGURL}"
: "${SAUVEGARDE_PHRASE:?Donnez la phrase secrète dans SAUVEGARDE_PHRASE}"
export SAUVEGARDE_PHRASE
dossier=${1:?Donnez le dossier où garder la sauvegarde}
mkdir -p "$dossier"
fichier="$dossier/missanye-$(date -u +%Y-%m-%dT%H%M%SZ).dump.enc"
trap 'rm -f "$fichier.partiel"' EXIT
pg_dump --format=custom --no-owner --dbname="$PGURL" \
  | openssl enc -aes-256-cbc -pbkdf2 -iter 600000 -salt -pass env:SAUVEGARDE_PHRASE -out "$fichier.partiel"
# Une sauvegarde illisible ne sert à rien : on relit son sommaire avant de la garder.
openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -pass env:SAUVEGARDE_PHRASE -in "$fichier.partiel" \
  | pg_restore --list | grep 'TABLE DATA public demande ' > /dev/null
mv "$fichier.partiel" "$fichier"
echo "Sauvegarde prête : $fichier ($(du -h "$fichier" | cut -f1))"
