package test;

import util.JsonUtils;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static test.TestIntegration.annuler;
import static test.TestIntegration.appeler;
import static test.TestIntegration.approuver;
import static test.TestIntegration.check;
import static test.TestIntegration.connecter;
import static test.TestIntegration.deposer;
import static test.TestIntegration.id;

public class TestNotifications {

    private static String omar;
    private static String nadia;
    private static String karim;
    private static String paul;

    public static void main(String[] args) {
        int resultat = 0;
        try {
            System.out.println("=== Tests des notifications en temps réel ===");
            TestIntegration.demarrerServeur();
            omar = connecter("omar.rh@entreprise.tn");
            nadia = connecter("nadia.manager@entreprise.tn");
            karim = connecter("karim@entreprise.tn");
            paul = connecter("paul@entreprise.tn");
            testerDemandeEmploye();
            testerDemandeManager();
            testerLecture();
            System.out.println("=== TOUS LES TESTS DE NOTIFICATIONS ONT RÉUSSI ===");
        } catch (Exception | AssertionError e) {
            System.out.println(e);
            resultat = 1;
        }
        System.exit(resultat);
    }

    private static void testerDemandeEmploye() throws Exception {
        check(appeler("GET", "/api/notifications/stream", null, null).code() == 401,
                "Sans connexion, pas de notifications");
        BlockingQueue<Map<String, Object>> fluxNadia = ecouter(nadia);
        BlockingQueue<Map<String, Object>> autreOngletNadia = ecouter(nadia);
        BlockingQueue<Map<String, Object>> fluxKarim = ecouter(karim);
        BlockingQueue<Map<String, Object>> fluxPaul = ecouter(paul);

        int acceptee = id(deposer(karim, "CONGE_SANS_SOLDE", "2027-12-06", "2027-12-07", null));
        verifierNotification(fluxNadia, "NOUVELLE_DEMANDE", "Karim");
        verifierNotification(autreOngletNadia, "NOUVELLE_DEMANDE", "Karim");
        approuver(nadia, acceptee, false);
        verifierNotification(fluxKarim, "DEMANDE_ACCEPTEE", "2027-12-06");
        annuler(karim, acceptee);
        verifierNotification(fluxNadia, "DEMANDE_ANNULEE", "Karim");

        int refusee = id(deposer(karim, "CONGE_SANS_SOLDE", "2027-12-08", "2027-12-09", null));
        verifierNotification(fluxNadia, "NOUVELLE_DEMANDE", "2027-12-08");
        appeler("POST", "/api/demandes/" + refusee + "/refuser", nadia, null);
        verifierNotification(fluxKarim, "DEMANDE_REFUSEE", "2027-12-08");
        check(fluxPaul.isEmpty(), "Paul ne reçoit pas les notifications des autres");
        System.out.println("Demande d'un employé OK");
    }

    private static void testerDemandeManager() throws Exception {
        BlockingQueue<Map<String, Object>> fluxOmar = ecouter(omar);
        BlockingQueue<Map<String, Object>> fluxNadia = ecouter(nadia);
        int demande = id(deposer(nadia, "CONGE_SANS_SOLDE", "2027-12-13", "2027-12-14", null));
        verifierNotification(fluxOmar, "NOUVELLE_DEMANDE", "manager Nadia");
        approuver(omar, demande, false);
        verifierNotification(fluxNadia, "DEMANDE_ACCEPTEE", "2027-12-13");
        System.out.println("Demande d'un manager OK");
    }

    private static void testerLecture() throws Exception {
        List<Integer> nonLues = nonLues(karim);
        check(nonLues.size() == 2, "Les deux notifications de Karim sont enregistrées dans la base");
        String premiere = "/api/notifications/" + nonLues.get(0) + "/lire";
        appeler("POST", premiere, paul, null);
        check(nonLues(karim).size() == 2, "Paul ne peut pas marquer comme lue une notification de Karim");
        appeler("POST", premiere, karim, null);
        check(nonLues(karim).size() == 1, "Karim marque une notification comme lue");
        appeler("POST", "/api/notifications/lire-tout", karim, null);
        check(nonLues(karim).isEmpty(), "Karim marque toutes ses notifications comme lues");
        System.out.println("Lecture des notifications OK");
    }

    private static BlockingQueue<Map<String, Object>> ecouter(String token) throws Exception {
        URI adresse = URI.create(TestIntegration.ADRESSE + "/api/notifications/stream?token=" + token);
        HttpResponse<Stream<String>> flux = TestIntegration.CLIENT.send(HttpRequest.newBuilder(adresse).build(),
                HttpResponse.BodyHandlers.ofLines());
        BlockingQueue<Map<String, Object>> recues = new LinkedBlockingQueue<>();
        Thread lecture = new Thread(() -> flux.body()
                .filter(ligne -> ligne.startsWith("data: "))
                .forEach(ligne -> recues.add(JsonUtils.parseObject(ligne.substring(6)))));
        lecture.setDaemon(true);
        lecture.start();
        Map<String, Object> accueil = recues.poll(5, TimeUnit.SECONDS);
        check(accueil != null && "ok".equals(accueil.get("status")), "Ouverture des notifications en temps réel");
        return recues;
    }

    private static void verifierNotification(BlockingQueue<Map<String, Object>> flux, String type, String texte)
            throws InterruptedException {
        Map<String, Object> recue = flux.poll(5, TimeUnit.SECONDS);
        check(recue != null, "Notification " + type + " non reçue en temps réel");
        check(type.equals(recue.get("type")) && String.valueOf(recue.get("message")).contains(texte),
                "Notification " + type + " attendue, reçue : " + recue);
    }

    private static List<Integer> nonLues(String token) throws Exception {
        List<Integer> nonLues = new ArrayList<>();
        for (Map<String, Object> notification : appeler("GET", "/api/notifications", token, null).liste()) {
            if (notification.get("lu").equals(false)) {
                nonLues.add((Integer) notification.get("id"));
            }
        }
        return nonLues;
    }
}
