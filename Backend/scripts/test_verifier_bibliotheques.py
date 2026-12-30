import contextlib
import io
import tempfile
import unittest
from unittest import mock

import verifier_bibliotheques as controle


class VerifierBibliothequesTest(unittest.TestCase):
    def lancer(self, faille):
        lignes = [f"   org.exemple:lib{i}:jar:1.{i}:compile -- module lib" for i in range(60)]
        lignes += ["   org.exemple:natif:jar:linux:2.0:runtime", "   org.exemple:essai:jar:3.0:test"]

        def reponse(chemin, corps=None):
            if chemin != "querybatch":
                return faille
            self.assertEqual(61, len(corps["queries"]))
            return {"results": [{"vulns": [{"id": faille["id"]}]}] + [{}] * 60}

        with tempfile.NamedTemporaryFile("w", suffix=".txt", encoding="utf-8") as liste:
            liste.write("\n".join(lignes))
            liste.flush()
            with mock.patch.object(controle, "appeler", reponse), mock.patch("sys.argv", ["x", liste.name]), \
                    contextlib.redirect_stdout(io.StringIO()):
                return controle.main()

    def test_une_faille_grave_est_refusee(self):
        self.assertEqual(1, self.lancer({"id": "GHSA-a", "database_specific": {"severity": "CRITICAL"}}))

    def test_une_gravite_inconnue_est_refusee(self):
        self.assertEqual(1, self.lancer({"id": "GHSA-b"}))

    def test_une_faille_moyenne_est_seulement_signalee(self):
        self.assertEqual(0, self.lancer({"id": "GHSA-c", "database_specific": {"severity": "MODERATE"}}))

    def test_une_faille_examinee_est_acceptee(self):
        self.assertEqual(0, self.lancer({"id": "GHSA-d", "aliases": ["CVE-2026-142242"], "database_specific": {"severity": "HIGH"}}))


if __name__ == "__main__":
    unittest.main()
