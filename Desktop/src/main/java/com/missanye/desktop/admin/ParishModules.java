package com.missanye.desktop.admin;

import java.util.*;

/** Native forms mirror the web forms and backend request DTOs, without exposing API field names. */
public final class ParishModules {
    private ParishModules(){}
    public enum Kind { TEXT, MULTILINE, INTEGER, MONEY, BOOLEAN, DATE, TIME, CHOICE, DAYS, TYPE, PASSWORD, BANK }
    public record Field(String key,String label,Kind kind,boolean required,List<String> options){
        public Field(String key,String label,Kind kind,boolean required,String... options){this(key,label,kind,required,List.of(options));}
    }
    public record Module(String id,String title,String read,String write,String createPath,String updatePath,boolean singleton,boolean removable,List<Field> fields){@Override public String toString(){return title;}}
    public static final List<String> DAYS=List.of("LUNDI","MARDI","MERCREDI","JEUDI","VENDREDI","SAMEDI","DIMANCHE");
    private static Field f(String key,String label,Kind kind,boolean required,String... options){return new Field(key,label,kind,required,options);}
    public static List<Module> all(){return List.of(
        new Module("schedules","Horaires habituels","schedule:read","schedule:manage","horaires","horaires",false,true,List.of(
            f("jourSemaine","Chaque semaine, le",Kind.CHOICE,false,DAYS.toArray(String[]::new)),f("heureCelebration","Heure",Kind.TIME,true),f("libelle","Nom de la messe",Kind.TEXT,false),f("dateSpecifique","Ou une date précise",Kind.DATE,false),f("uniqueSurParoisse","Seule messe de ce jour",Kind.BOOLEAN,false),f("natureHonoraire","Tarif à cette date",Kind.CHOICE,false,"NORMALE","DOMINICALE","SPECIALE"),f("isActive","Proposé aux fidèles",Kind.BOOLEAN,true))),
        new Module("types","Demandes proposées","request-type:read","request-type:manage","type-demandes","type-demandes",false,true,List.of(
            f("libelle","Nom de la demande",Kind.TEXT,true),f("description","Description",Kind.MULTILINE,false),f("typeDemandeEnum","Catégorie",Kind.CHOICE,true,"EUCHARISTIE","SACRAMENT","SACRAMENTAUX"),f("delaiMinimumHeures","À demander au moins (heures avant)",Kind.INTEGER,true),f("joursCelebrationAutorises","Jours possibles",Kind.DAYS,true),f("isActive","Proposé aux fidèles",Kind.BOOLEAN,true))),
        new Module("prices","Tarifs","pricing:read","pricing:manage","forfait-tarifs","forfait-tarifs",false,true,List.of(
            f("typeDemandePublicId","Type de demande",Kind.TYPE,true),f("codeForfait","Code",Kind.TEXT,false),f("nomForfait","Nom du tarif",Kind.TEXT,true),f("natureForfait","Genre de tarif",Kind.CHOICE,true,"NORMALE","DOMINICALE","SPECIALE"),f("montantForfait","Montant (F CFA)",Kind.MONEY,true),f("nombreJour","Durée en jours",Kind.INTEGER,false),f("nombreCelebration","Nombre de messes",Kind.INTEGER,true),f("joursCelebrationAutorises","Jours possibles",Kind.DAYS,true),f("heurePersonnalise","Le fidèle peut demander une autre heure",Kind.BOOLEAN,true),f("libelle","Description",Kind.MULTILINE,false),f("isActive","Proposé aux fidèles",Kind.BOOLEAN,true))),
        new Module("choirs","Chorales","choir:read","choir:manage","paroisses/{parish}/chorales","chorales",false,true,List.of(f("nom","Nom de la chorale",Kind.TEXT,true),f("description","Description",Kind.MULTILINE,false))),
        new Module("team","Équipe","user:manage","user:manage","admin/users","admin/users",false,true,List.of(
            f("nom","Nom",Kind.TEXT,true),f("prenom","Prénoms",Kind.TEXT,true),f("username","Identifiant de connexion",Kind.TEXT,true),f("email","E-mail",Kind.TEXT,false),f("telephone","Téléphone",Kind.TEXT,false),f("password","Mot de passe de départ",Kind.PASSWORD,false),f("role","Son rôle",Kind.CHOICE,true,"SECRETAIRE","CURE","COMPTABLE_LOCAL","ADMIN"),f("roleParoisse","Ses droits dans la paroisse",Kind.CHOICE,true,"ADMIN","GESTIONNAIRE","SECRETAIRE","CONSULTATION"),f("isActive","Peut se connecter",Kind.BOOLEAN,true))),
        new Module("parish","Reçu","parish:read","parish-settings:manage",null,"paroisses/{parish}/coordonnees",true,false,List.of(
            f("email","E-mail de la paroisse",Kind.TEXT,false),f("telephone","Téléphone",Kind.TEXT,false),f("nomBanque","Banque",Kind.BANK,false,"Ecobank Togo","Orabank Togo","Banque Atlantique Togo","Union Togolaise de Banque (UTB)","Bank of Africa — Togo (BOA)","Banque Internationale pour l’Afrique au Togo (BIA)","BSIC — Togo","Coris Bank International — Togo","International Business Bank Togo (IB Bank)","Société Interafricaine de Banque (SIAB)","SUNU Bank Togo","NSIA Banque (succursale du Togo)","Société Générale (succursale du Togo)","Banque de Développement du Mali (succ. Togo)"),f("titulaireCompte","Titulaire du compte",Kind.TEXT,false),f("ibanOrRib","Numéro de compte (RIB)",Kind.TEXT,false))),
        new Module("profile","Mon profil","profile:read","profile:read",null,"admin/profile",true,false,List.of(f("nom","Nom",Kind.TEXT,true),f("prenom","Prénoms",Kind.TEXT,true),f("email","E-mail",Kind.TEXT,false),f("telephone","Téléphone",Kind.TEXT,false))),
        new Module("password","Mot de passe","profile:read","profile:read",null,"admin/profile/password",true,false,List.of(f("currentPassword","Mot de passe actuel",Kind.PASSWORD,true),f("newPassword","Nouveau mot de passe",Kind.PASSWORD,true),f("confirmPassword","Confirmer le nouveau mot de passe",Kind.PASSWORD,true))),
        new Module("celebrations","Intentions à lire","dashboard:view","celebration-schedule:manage",null,null,false,false,List.of()),
        new Module("programme","Un jour précis","schedule:read","schedule:manage",null,null,false,false,List.of()),
        new Module("archives","Demandes archivées","demand:audit",null,null,null,false,false,List.of()),
        new Module("pastoral","Vie pastorale","pastoral:read",null,null,null,true,false,List.of()),
        new Module("collections","Quêtes et recettes","collection:read",null,null,null,false,false,List.of()),
        new Module("liturgy","Équipes liturgiques","schedule:read",null,null,null,false,false,List.of()),
        new Module("invoices","Factures","invoice:read",null,null,null,false,false,List.of()),
        new Module("payments","Paiements","payment:read",null,null,null,false,false,List.of()),
        new Module("cash","Espèces au secrétariat","treasury:read",null,null,null,false,false,List.of()),
        new Module("account","Payé en ligne","treasury:read",null,null,null,true,false,List.of()),
        new Module("transfers","Virements","treasury:read","treasury:manage","comptabilite/reversements",null,false,false,List.of(f("montant","Montant demandé (F CFA)",Kind.INTEGER,true),f("motif","Motif",Kind.MULTILINE,false)))
    );}
    /** Entrée du menu : son bouton, son titre et les rubriques qu'elle réunit en onglets. */
    public record Entry(String button,String title,List<String> modules){}
    public static final List<Entry> MENU=List.of(
        new Entry("navCelebrations","Intentions à lire",List.of("celebrations")),new Entry("navPayments","Paiements",List.of("payments")),
        new Entry("navTreasury","Trésorerie",List.of("cash","account","transfers")),new Entry("navCollections","Quêtes et recettes",List.of("collections")),new Entry("navInvoices","Factures",List.of("invoices")),
        new Entry("navLiturgy","Équipes liturgiques",List.of("liturgy")),new Entry("navPastoral","Vie pastorale",List.of("pastoral")),new Entry("navChoirs","Chorales",List.of("choirs")),
        new Entry("navCalendar","Horaires des messes",List.of("schedules","programme")),new Entry("navCatalog","Messes et tarifs",List.of("types","prices")),new Entry("navReceipt","Reçu et coordonnées",List.of("parish")),new Entry("navTeam","Équipe",List.of("team")),new Entry("navArchives","Demandes archivées",List.of("archives")),
        new Entry("navProfile","Mon profil",List.of("profile","password")));
    public static Entry menu(String module){return MENU.stream().filter(entry->entry.modules().contains(module)).findFirst().orElseThrow(()->new IllegalArgumentException("Rubrique inconnue."));}
    /** Permission de lecture d'une rubrique. */
    public static String reading(String module){return all().stream().filter(m->m.id().equals(module)).findFirst().orElseThrow().read();}
    public static String label(String value){return switch(value){case "PAYE","NON_PAYE","EN_ATTENTE","ECHOUE","VALIDEE","REJETEE","ANNULEE","TERMINEE"->com.missanye.desktop.model.ScreenFormats.state(value);case "REJETE"->"Refusé";case "ESPECES"->"Espèces";case "EUCHARISTIE"->"Eucharistie";case "SACRAMENT"->"Sacrement";case "SACRAMENTAUX"->"Sacramentaux";case "NORMALE"->"Ordinaire";case "DOMINICALE"->"Dominicale";case "SPECIALE"->"Spéciale";case "SECRETAIRE"->"Secrétaire";case "CURE"->"Curé";case "COMPTABLE_LOCAL"->"Comptable";case "ADMIN"->"Administrateur";case "GESTIONNAIRE"->"Gestionnaire";case "CONSULTATION"->"Consultation";default->value.isEmpty()?"—":value.substring(0,1)+value.substring(1).toLowerCase(Locale.FRANCE).replace('_',' ');};}
}
