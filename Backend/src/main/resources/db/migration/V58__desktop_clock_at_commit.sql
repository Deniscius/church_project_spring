-- Le compteur de synchronisation d'une paroisse était réservé dès le début d'un dépôt : les dépôts suivants
-- attendaient toute sa durée, chacun avec une connexion à la base. Il est maintenant pris juste avant
-- l'enregistrement final. L'ordre des numéros reste celui des enregistrements : une lecture ne saute aucun changement.
-- Une migration qui modifie des lignes de ces tables puis leur structure doit exécuter entre les deux :
-- SET CONSTRAINTS ALL IMMEDIATE.
DROP TRIGGER desktop_demande_change ON demande;
DROP TRIGGER desktop_date_change ON demande_date;
DROP TRIGGER desktop_invoice_change ON facture;
DROP TRIGGER desktop_payment_change ON details_paiement;

CREATE CONSTRAINT TRIGGER desktop_demande_change AFTER INSERT OR UPDATE OR DELETE ON demande
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION desktop_track_demand_change();
CREATE CONSTRAINT TRIGGER desktop_date_change AFTER INSERT OR UPDATE OR DELETE ON demande_date
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION desktop_track_demand_change();
CREATE CONSTRAINT TRIGGER desktop_invoice_change AFTER INSERT OR UPDATE OR DELETE ON facture
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION desktop_track_demand_change();
CREATE CONSTRAINT TRIGGER desktop_payment_change AFTER INSERT OR UPDATE OR DELETE ON details_paiement
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION desktop_track_demand_change();
