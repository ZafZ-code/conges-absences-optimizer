package test;

import dao.DatabaseConnection;
import server.ApiServer;
import util.JsonUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class TestIntegration {

    private static final String BASE_DE_TEST = "conges_absences_test";
    private static final int PORT = 8099;
    static final String ADRESSE = "http://localhost:" + PORT;
    static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    private static String omar;
    private static String nadia;
    private static String lea;
    private static String karim;
    private static String sonia;
    private static String paul;

    record Reponse(int code, Object donnees) {

        @SuppressWarnings("unchecked")
        Map<String, Object> objet() {
            return (Map<String, Object>) donnees;
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> liste() {
            return (List<Map<String, Object>>) donnees;
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> demande() {
            return (Map<String, Object>) objet().get("demande");
        }

        String erreur() {
            return String.valueOf(objet().get("error"));
        }
    }

    public static void main(String[] args) {
        int resultat = 0;
        try {
            System.out.println("=== Tests d'intégration avec le serveur ===");
            demarrerServeur();
            testerConnexion();
            testerDemandes();
            testerConflits();
            testerConfidentialite();
            System.out.println("=== TOUS LES TESTS D'INTÉGRATION ONT RÉUSSI ===");
        } catch (Exception | AssertionError e) {
            System.out.println(e);
            resultat = 1;
        }
        System.exit(resultat);
    }

    static void demarrerServeur() throws Exception {
        System.setProperty("db.name", BASE_DE_TEST);
        DatabaseConnection.initializeSchema(Paths.get("database", "schema.sql"));
        try (Connection conn = DatabaseConnection.getConnection();
             Statement st = conn.createStatement()) {
            check(BASE_DE_TEST.equals(conn.getCatalog()), "Les tests doivent utiliser la base " + BASE_DE_TEST);
            st.executeUpdate("DROP DATABASE " + BASE_DE_TEST);
        }
        new ApiServer().start(PORT);
    }

    private static void testerConnexion() throws Exception {
        check(appeler("GET", "/api/demandes", null, null).code() == 401, "Sans connexion, le serveur refuse l'accès");
        check(appeler("POST", "/api/auth/login", null,
                Map.of("email", "lea@entreprise.tn", "password", "faux")).code() == 401, "Mauvais mot de passe refusé");
        omar = connecter("omar.rh@entreprise.tn");
        nadia = connecter("nadia.manager@entreprise.tn");
        lea = connecter("lea@entreprise.tn");
        karim = connecter("karim@entreprise.tn");
        sonia = connecter("sonia@entreprise.tn");
        paul = connecter("paul@entreprise.tn");
        System.out.println("Connexion OK");
    }

    private static void testerDemandes() throws Exception {
        Reponse depot = deposer(lea, "CONGE_PAYE", "2027-08-09", "2027-08-13", null);
        check(depot.code() == 201, "Dépôt de la demande de Léa");
        check(depot.demande().get("nombreJours").equals(4), "Léa : 4 jours ouvrés, le 13 août est férié");
        check(depot.demande().get("statut").equals("EN_ATTENTE"), "Une nouvelle demande est en attente");
        check(solde(lea) == 10, "Une demande en attente ne change pas le solde");

        Reponse karimDepot = deposer(karim, "CONGE_PAYE", "2027-08-06", "2027-08-10", null);
        check(karimDepot.demande().get("nombreJours").equals(3), "Karim : 3 jours ouvrés, le week-end est exclu");
        check(annuler(karim, id(karimDepot)).demande().get("statut").equals("ANNULEE"), "Karim annule sa demande");
        check(solde(karim) == 20, "Une demande en attente annulée ne change pas le solde");

        check(approuver(nadia, id(depot), false).demande().get("statut").equals("APPROUVEE"), "Nadia approuve Léa");
        check(solde(lea) == 6, "Solde de Léa après approbation : 6");
        check(annuler(lea, id(depot)).code() == 200, "Léa annule sa demande approuvée");
        check(solde(lea) == 10, "Solde de Léa après annulation : 10");
        check(annuler(lea, id(depot)).code() == 400, "Une demande annulée ne peut pas être annulée deux fois");

        Reponse refusee = deposer(lea, "CONGE_SANS_SOLDE", "2027-06-07", "2027-06-08", null);
        check(appeler("POST", "/api/demandes/" + id(refusee) + "/refuser", nadia, null)
                .demande().get("statut").equals("REFUSEE"), "Nadia refuse une demande");

        int octobre = id(deposer(karim, "CONGE_PAYE", "2027-10-04", "2027-10-08", null));
        approuver(nadia, octobre, false);
        check(solde(karim) == 15, "Solde de Karim après 5 jours approuvés : 15");
        check(appeler("POST", "/api/jours-feries", omar,
                Map.of("date", "2027-10-06", "libelle", "Jour ajouté après coup")).code() == 201, "RH ajoute un jour férié");
        annuler(karim, octobre);
        check(solde(karim) == 20, "Karim récupère les 5 jours retirés, même si un jour férié a été ajouté entre-temps");
        System.out.println("Demandes OK");
    }

    private static void testerConflits() throws Exception {
        verifierRefus(deposer(paul, "CONGE_PAYE", "2027-08-09", "2027-08-20", null), "Solde insuffisant");

        deposer(lea, "CONGE_PAYE", "2027-08-09", "2027-08-13", null);
        verifierRefus(deposer(lea, "CONGE_PAYE", "2027-08-12", "2027-08-16", null), "Chevauchement");

        LocalDate bientot = LocalDate.now().plusDays(3);
        verifierRefus(deposer(sonia, "CONGE_PAYE", bientot.toString(), bientot.plusDays(4).toString(), null),
                "Délai de prévenance");
        verifierRefus(deposer(paul, "MALADIE", "2027-07-05", "2027-07-07", null), "Justificatif manquant");
        verifierRefus(deposer(karim, "CONGE_PAYE", "2027-05-03", "2027-05-24", null), "Durée maximale dépassée");
        Reponse quinzeJours = deposer(karim, "CONGE_PAYE", "2027-05-03", "2027-05-21", null);
        check(quinzeJours.demande().get("nombreJours").equals(15), "Un congé payé de 15 jours ouvrés est accepté");
        annuler(karim, id(quinzeJours));

        approuver(nadia, id(deposer(karim, "CONGE_PAYE", "2027-07-26", "2027-07-30", null)), false);
        int demandeSonia = id(deposer(sonia, "CONGE_PAYE", "2027-07-28", "2027-08-02", null));
        Reponse alerte = approuver(nadia, demandeSonia, false);
        check(alerte.code() == 409, "Nadia est alertée quand l'effectif minimal n'est plus respecté");
        check(alerte.objet().get("joursSousEffectif").equals(List.of("2027-07-28", "2027-07-29", "2027-07-30")),
                "Jours sous l'effectif minimal : 28, 29 et 30 juillet");
        check(alerte.objet().get("datesAlternatives") != null, "Le serveur propose d'autres dates");
        check(solde(sonia) == 12, "Une alerte ne change pas le solde");
        check(approuver(nadia, demandeSonia, true).demande().get("statut").equals("APPROUVEE"),
                "Nadia confirme malgré l'alerte");
        check(solde(sonia) == 8, "Solde de Sonia après confirmation : 8");

        int demandeNadia = id(deposer(nadia, "CONGE_PAYE", "2027-09-20", "2027-09-20", null));
        check(approuver(nadia, demandeNadia, false).code() == 400, "Nadia ne valide pas sa propre demande");
        check(approuver(omar, demandeNadia, false).demande().get("statut").equals("APPROUVEE"), "Les RH la valident");

        int demandeKarim = id(deposer(karim, "CONGE_SANS_SOLDE", "2027-11-01", "2027-11-02", null));
        check(approuver(lea, demandeKarim, false).code() == 403, "Un employé ne peut pas approuver");
        check(annuler(lea, demandeKarim).code() == 403, "Léa ne peut pas annuler la demande de Karim");
        System.out.println("Conflits OK");
    }

    private static void testerConfidentialite() throws Exception {
        Reponse maladie = deposer(paul, "MALADIE", "2027-07-05", "2027-07-07", "Certificat CM-01");
        check(maladie.demande().get("statut").equals("APPROUVEE"), "Une maladie avec justificatif est acceptée");
        check(solde(paul) == 5, "Une maladie ne change pas le solde");
        check(motifDansLeCalendrier(lea, id(maladie)).equals("Absent"), "Une collègue voit seulement « Absent »");
        check(motifDansLeCalendrier(omar, id(maladie)).equals("Maladie"), "Les RH voient le motif");

        String justificatif = "/api/demandes/" + id(maladie) + "/justificatif";
        check(appeler("GET", justificatif, nadia, null).objet().get("reference").equals("Certificat CM-01"),
                "La manager consulte le justificatif");
        check(appeler("GET", justificatif, lea, null).code() == 403, "Une collègue ne voit pas le justificatif");
        System.out.println("Confidentialité OK");
    }

    static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("ÉCHEC : " + message);
        }
    }

    private static void verifierRefus(Reponse reponse, String motif) {
        check(reponse.code() == 400 && reponse.erreur().contains(motif), "Refus attendu : " + motif);
    }

    static Reponse appeler(String methode, String chemin, String token, Map<String, Object> corps)
            throws Exception {
        HttpRequest.BodyPublisher contenu = corps == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(JsonUtils.toJson(corps));
        HttpRequest.Builder requete = HttpRequest.newBuilder(URI.create(ADRESSE + chemin)).method(methode, contenu);
        if (token != null) {
            requete.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> reponse = CLIENT.send(requete.build(), HttpResponse.BodyHandlers.ofString());
        Map<String, Object> json = JsonUtils.parseObject("{\"donnees\":" + reponse.body() + "}");
        return new Reponse(reponse.statusCode(), json.get("donnees"));
    }

    static String connecter(String email) throws Exception {
        Reponse reponse = appeler("POST", "/api/auth/login", null, Map.of("email", email, "password", "123456"));
        check(reponse.code() == 200, "Connexion de " + email);
        return String.valueOf(reponse.objet().get("token"));
    }

    static Reponse deposer(String token, String type, String debut, String fin, String reference)
            throws Exception {
        Map<String, Object> corps = new HashMap<>(Map.of("type", type, "dateDebut", debut, "dateFin", fin));
        if (reference != null) {
            corps.put("justificatifFourni", true);
            corps.put("justificatifReference", reference);
        }
        return appeler("POST", "/api/demandes", token, corps);
    }

    static Reponse approuver(String token, int demande, boolean confirmer) throws Exception {
        return appeler("POST", "/api/demandes/" + demande + "/approuver", token, Map.of("confirmEffectif", confirmer));
    }

    static Reponse annuler(String token, int demande) throws Exception {
        return appeler("POST", "/api/demandes/" + demande + "/annuler", token, null);
    }

    static int id(Reponse reponse) {
        check(reponse.code() == 201, "Dépôt refusé : " + reponse.donnees());
        return (Integer) reponse.demande().get("id");
    }

    private static int solde(String token) throws Exception {
        return (Integer) appeler("GET", "/api/auth/me", token, null).objet().get("soldeConge");
    }

    @SuppressWarnings("unchecked")
    private static String motifDansLeCalendrier(String token, int demande) throws Exception {
        Object absences = appeler("GET", "/api/calendrier", token, null).objet().get("absences");
        for (Map<String, Object> absence : (List<Map<String, Object>>) absences) {
            if (absence.get("id").equals(demande)) {
                return String.valueOf(absence.get("typeLibelle"));
            }
        }
        return "introuvable";
    }
}
