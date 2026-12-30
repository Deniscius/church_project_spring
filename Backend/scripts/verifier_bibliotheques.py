#!/usr/bin/env python3
"""Refuse une bibliothèque livrée avec le serveur si une faille grave est connue.

Entrée : le fichier produit par « mvn dependency:list -DincludeScope=runtime -DoutputFile=... ».
Les failles viennent de la base publique osv.dev. Seuls des noms et des versions de bibliothèques sont envoyés.
"""
import json
import re
import sys
import urllib.request

API = "https://api.osv.dev/v1/"
GRAVES = {"HIGH", "CRITICAL"}

SANS_CORRECTIF = "aucun correctif pour Spring Boot 3.5 ; à retirer avec le passage à Spring Boot 4"
# Failles examinées une à une : la fonction touchée n'est pas utilisée ici.
EXAMINEES = {
    "CVE-2026-59414": f"filtres de chemins fournis par Spring Boot non utilisés ; {SANS_CORRECTIF}",
    "CVE-2026-59313": f"envois en continu (SSE fonctionnels) non utilisés ; {SANS_CORRECTIF}",
    "CVE-2026-47890": f"envois en continu de fragments non utilisés ; {SANS_CORRECTIF}",
    "CVE-2026-47884": f"pages XSLT non utilisées ; {SANS_CORRECTIF}",
    "CVE-2026-59282": f"formulaires liés à des objets non utilisés, tout passe en JSON ; {SANS_CORRECTIF}",
    "CVE-2026-47889": f"serveur Jetty non utilisé ; {SANS_CORRECTIF}",
    "CVE-2026-142242": "jetons chiffrés refusés avant lecture ; aucun correctif publié",
}


def bibliotheques(texte):
    trouvees = re.findall(r"^\s*([\w.\-]+):([\w.\-]+):jar:(?:[\w.\-]+:)?([\w.\-]+):(?:compile|runtime)\b", texte, re.M)
    return sorted({(f"{groupe}:{nom}", version) for groupe, nom, version in trouvees})


def appeler(chemin, corps=None):
    donnees = None if corps is None else json.dumps(corps).encode()
    requete = urllib.request.Request(API + chemin, donnees, {"Content-Type": "application/json"})
    with urllib.request.urlopen(requete, timeout=30) as reponse:
        return json.load(reponse)


def noms(faille):
    return [faille["id"], *faille.get("aliases", [])]


def main():
    liste = bibliotheques(open(sys.argv[1], encoding="utf-8").read())
    if len(liste) < 50:
        sys.exit(f"Liste incomplète : {len(liste)} bibliothèques lues.")
    questions = [{"package": {"ecosystem": "Maven", "name": nom}, "version": version} for nom, version in liste]
    resultats = appeler("querybatch", {"queries": questions})["results"]
    details, refus = {}, []
    for (nom, version), resultat in zip(liste, resultats, strict=True):
        for reference in resultat.get("vulns", []):
            faille = details.setdefault(reference["id"], None) or appeler("vulns/" + reference["id"])
            details[reference["id"]] = faille
            gravite = faille.get("database_specific", {}).get("severity", "HIGH")
            examinee = next((n for n in noms(faille) if n in EXAMINEES), None)
            etat = "examinée" if examinee else "À CORRIGER" if gravite in GRAVES else "à suivre"
            print(f"{etat} | {gravite} | {nom} {version} | {' '.join(noms(faille))} | {EXAMINEES.get(examinee, faille.get('summary', ''))}")
            if etat == "À CORRIGER":
                refus.append(nom)
    print(f"{len(liste)} bibliothèques vérifiées, {len(set(refus))} à corriger.")
    return 1 if refus else 0


if __name__ == "__main__":
    sys.exit(main())
