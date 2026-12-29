#!/usr/bin/env bash
# Lance l'image livrée à Render avec ses vraies limites (512 Mo, profil prod, deux comptes PostgreSQL)
# et vérifie que les pages lues par un fidèle répondent.
# Usage : verifier_image.sh IMAGE HOTE BASE PROPRIETAIRE MOT_DE_PASSE   (base de test déjà migrée, jamais une vraie)
set -euo pipefail
image=$1 hote=$2 base=$3 proprietaire=$4 secret=$5
dossier=$(cd "$(dirname "$0")" && pwd)
conteneur=missanye-verification
url=http://127.0.0.1:18081
export PGPASSWORD=$secret
sql() { psql -h "$hote" -U "$proprietaire" -d "$base" -v ON_ERROR_STOP=1 -qAt "$@"; }

sql -c "DO \$\$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='missanye_verification') THEN
    CREATE ROLE missanye_verification LOGIN PASSWORD 'verification-locale';
  END IF; END \$\$"
sql -v runtime_role=missanye_verification -v migration_role="$proprietaire" -f "$dossier/configure_runtime_role.sql" > /dev/null
paroisse=$(sql -c "SELECT public_id FROM paroisse ORDER BY id LIMIT 1")

trap 'docker rm -f "$conteneur" > /dev/null 2>&1 || true' EXIT
debut=$SECONDS
docker run -d --name "$conteneur" --network host --memory 512m --memory-swap 512m --cpus "${PROCESSEUR:-1}" \
  -e PORT=18081 -e SPRING_DATASOURCE_URL="jdbc:postgresql://$hote:5432/$base" \
  -e SPRING_DATASOURCE_USERNAME=missanye_verification -e SPRING_DATASOURCE_PASSWORD=verification-locale \
  -e FLYWAY_USER="$proprietaire" -e FLYWAY_PASSWORD="$secret" \
  -e JWT_SECRET=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY= \
  -e APP_CORS_ALLOWED_ORIGINS=https://www.example.com -e APP_URL=https://www.example.com \
  -e SPRING_MAIL_HOST=127.0.0.1 -e SASPAY_ENABLED=false "$image" > /dev/null

echec() { echo "ÉCHEC : $1"; docker logs --tail 60 "$conteneur"; exit 1; }
until curl -fsS -o /dev/null "$url/actuator/health/liveness" 2> /dev/null; do
  [ "$(docker inspect -f '{{.State.Running}}' "$conteneur")" = true ] || echec "le serveur s'est arrêté au démarrage"
  [ $((SECONDS - debut)) -lt 300 ] || echec "le serveur n'a pas démarré en cinq minutes"
  sleep 1
done
echo "Prêt en $((SECONDS - debut)) s"

verifier() {
  code=$(curl -s -o /dev/null -w '%{http_code}' -m 60 "$url$2")
  [ "$code" = "$1" ] || echec "$2 répond $code au lieu de $1"
  echo "$code $2"
}
for tour in 1 2 3; do
  verifier 200 /doyennes
  verifier 200 /paroisses/public
  verifier 200 /horaires/public/paroisses-actives
  verifier 200 /type-paiement
  verifier 200 "/type-demandes/paroisse/$paroisse"
  verifier 200 "/horaires/paroisse/$paroisse/programme"
  verifier 404 /demandes/code/MS-ABCDEF
  verifier 401 /auth/me
done
sleep 10 # fin de la mise en route en arrière-plan
if docker logs "$conteneur" 2>&1 | grep -E "impossible à préparer|java.lang.OutOfMemoryError"; then echec "erreur pendant la mise en route"; fi
[ "$(docker inspect -f '{{.State.OOMKilled}} {{.RestartCount}}' "$conteneur")" = "false 0" ] || echec "mémoire insuffisante"
docker stats --no-stream --format 'Mémoire : {{.MemUsage}}' "$conteneur"
