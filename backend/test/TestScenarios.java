package test;

import model.*;
import util.PasswordUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

/**
 * Validation automatisée des 7 scénarios fonctionnels et techniques du sujet.
 */
public class TestScenarios {

    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("ÉCHEC : " + msg);
        }
    }

    public static void main(String[] args) {
        System.out.println("=== Démarrage des 7 scénarios de test ===");

        // SCÉNARIO 1 : Gestion des entités
        Equipe support = new Equipe(1, "Support", 4);
        String hash = PasswordUtils.hashPassword("secret123");
        check(!hash.contains("secret123") && PasswordUtils.verifyPassword("secret123", hash),
                "Le mot de passe doit être haché et vérifiable");

        RessourceHumaine omar = new RessourceHumaine(1, "Ben Ali", "Omar", "omar.rh@entreprise.tn", hash);
        Manager nadia = new Manager(2, "Trabelsi", "Nadia", "nadia@entreprise.tn", hash, "MAT-01", 8, 18, support);
        Employe lea = new Employe(3, "Mansouri", "Léa", "lea@entreprise.tn", hash, "MAT-02", 2, 10);
        Employe karim = new Employe(4, "Gharbi", "Karim", "karim@entreprise.tn", hash, "MAT-03", 6, 20);
        Employe sonia = new Employe(5, "Khelifi", "Sonia", "sonia@entreprise.tn", hash, "MAT-04", 3, 12);
        Employe paul = new Employe(6, "Moreau", "Paul", "paul@entreprise.tn", hash, "MAT-05", 1, 5);

        omar.ajouterEquipe(support);
        for (Employe e : List.of(nadia, lea, karim, sonia, paul)) {
            omar.ajouterEmploye(e);
            support.ajouterEmploye(e);
        }

        JourFerie feteRep = new JourFerie(1, LocalDate.of(2027, 7, 25), "Fête de la République");
        JourFerie feteFemme = new JourFerie(2, LocalDate.of(2027, 8, 13), "Fête de la Femme");
        JourFerie erreur = new JourFerie(3, LocalDate.of(2027, 8, 14), "Erreur");
        omar.ajouterJourFerie(feteRep);
        omar.ajouterJourFerie(feteFemme);
        omar.ajouterJourFerie(erreur);
        omar.supprimerJourFerie(3);
        check(omar.getJoursFeries().size() == 2, "2 jours fériés doivent rester après suppression");

        // Congés approuvés août 2026 pour la rotation
        DemandeAbsence karim2026 = new DemandeAbsence(1, karim, TypeAbsence.CONGE_PAYE,
                LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 14), omar.getDatesFeriees());
        karim.enregistrerAbsencePassee(karim2026);
        DemandeAbsence paul2026 = new DemandeAbsence(2, paul, TypeAbsence.CONGE_PAYE,
                LocalDate.of(2026, 8, 17), LocalDate.of(2026, 8, 21), omar.getDatesFeriees());
        paul.enregistrerAbsencePassee(paul2026);

        lea.setSoldeConge(15);
        lea.setSoldeConge(10);
        check(lea.getSoldeConge() == 10, "Solde de Léa remis à 10");
        System.out.println("Scénario 1 OK");

        // SCÉNARIO 2 : Création et validation d'une demande
        DemandeAbsence dLeaAout = new DemandeAbsence(3, lea, TypeAbsence.CONGE_PAYE,
                LocalDate.of(2027, 8, 9), LocalDate.of(2027, 8, 13), omar.getDatesFeriees());
        lea.deposerDemande(dLeaAout, null);
        check(dLeaAout.getNombreJours() == 4, "Durée Léa 9-13 août 2027 = 4 jours (13 août férié)");

        DemandeAbsence dKarimAnnulee = new DemandeAbsence(4, karim, TypeAbsence.CONGE_PAYE,
                LocalDate.of(2027, 8, 6), LocalDate.of(2027, 8, 10), omar.getDatesFeriees());
        karim.deposerDemande(dKarimAnnulee, null);
        check(dKarimAnnulee.getNombreJours() == 3, "Durée Karim 6-10 août 2027 = 3 jours (week-end exclu)");
        karim.annulerDemande(4);
        check(dKarimAnnulee.getStatut() == StatutDemande.ANNULEE && karim.getSoldeConge() == 20,
                "Demande annulée de Karim ne décompte rien");

        check(nadia.approuverDemande(dLeaAout), "Nadia approuve la demande de Léa");
        check(lea.getSoldeConge() == 6, "Solde de Léa passe de 10 à 6");
        System.out.println("Scénario 2 OK");

        // SCÉNARIO 3 : Détection des conflits
        DemandeAbsence dPaul9j = new DemandeAbsence(5, paul, TypeAbsence.CONGE_PAYE,
                LocalDate.of(2027, 8, 9), LocalDate.of(2027, 8, 20), omar.getDatesFeriees());
        boolean paulRefuse = false;
        try { paul.deposerDemande(dPaul9j, null); } catch (IllegalArgumentException e) { paulRefuse = true; }
        check(paulRefuse, "Demande de Paul (9j > 5j disponibles) refusée");

        DemandeAbsence dLeaChevauche = new DemandeAbsence(6, lea, TypeAbsence.CONGE_PAYE,
                LocalDate.of(2027, 8, 12), LocalDate.of(2027, 8, 16), omar.getDatesFeriees());
        boolean leaChevRefuse = false;
        try { lea.deposerDemande(dLeaChevauche, null); } catch (IllegalArgumentException e) { leaChevRefuse = true; }
        check(leaChevRefuse, "Demande de Léa refusée pour chevauchement");

        DemandeAbsence dKarimJuil = new DemandeAbsence(7, karim, TypeAbsence.CONGE_PAYE,
                LocalDate.of(2027, 7, 26), LocalDate.of(2027, 7, 30), omar.getDatesFeriees());
        karim.deposerDemande(dKarimJuil, null);
        check(nadia.approuverDemande(dKarimJuil), "Karim approuvé du 26 au 30 juillet");

        DemandeAbsence dSoniaJuil = new DemandeAbsence(8, sonia, TypeAbsence.CONGE_PAYE,
                LocalDate.of(2027, 7, 28), LocalDate.of(2027, 8, 2), omar.getDatesFeriees());
        sonia.deposerDemande(dSoniaJuil, null);
        List<LocalDate> sousEff = nadia.joursSousEffectif(dSoniaJuil);
        check(sousEff.equals(List.of(
                LocalDate.of(2027, 7, 28),
                LocalDate.of(2027, 7, 29),
                LocalDate.of(2027, 7, 30))), "Alerte sous-effectif uniquement les 28, 29, 30 juillet");
        check(!nadia.approuverDemande(dSoniaJuil), "Approbation simple bloquée sans confirmation");
        nadia.confirmerDepassementEff(dSoniaJuil);
        check(dSoniaJuil.getStatut() == StatutDemande.APPROUVEE && dSoniaJuil.getNombreJours() == 4,
                "Demande de Sonia (4 jours) approuvée après confirmation");
        System.out.println("Scénario 3 OK");

        // SCÉNARIO 4 : Règles de gestion
        DemandeAbsence dLeaDelai = new DemandeAbsence(9, lea, TypeAbsence.CONGE_PAYE,
                LocalDate.now().plusDays(3), LocalDate.now().plusDays(5), omar.getDatesFeriees());
        boolean delaiRefuse = false;
        try { lea.deposerDemande(dLeaDelai, null); } catch (IllegalArgumentException e) { delaiRefuse = true; }
        check(delaiRefuse, "Congé payé dans 3 jours refusé (préavis 7j)");

        DemandeAbsence dPaulMaladie = new DemandeAbsence(10, paul, TypeAbsence.MALADIE,
                LocalDate.of(2027, 7, 5), LocalDate.of(2027, 7, 7), omar.getDatesFeriees());
        boolean malSansJustif = false;
        try { paul.deposerDemande(dPaulMaladie, null); } catch (IllegalArgumentException e) { malSansJustif = true; }
        check(malSansJustif, "Maladie sans justificatif refusée");

        paul.deposerDemande(dPaulMaladie, new Justificatif(1, "Certificat médical CM-01"));
        dPaulMaladie.setStatut(StatutDemande.APPROUVEE);
        check(paul.getSoldeConge() == 5, "Solde de Paul inchangé après maladie");
        check("Absent".equals(dPaulMaladie.consulterMotif(lea)), "Collègue voit 'Absent' sans motif");
        check("Maladie".equals(dPaulMaladie.consulterMotif(omar)), "RH voit le motif 'Maladie'");

        DemandeAbsence dNadiaSept = new DemandeAbsence(11, nadia, TypeAbsence.CONGE_PAYE,
                LocalDate.of(2027, 9, 20), LocalDate.of(2027, 9, 20), omar.getDatesFeriees());
        nadia.deposerDemande(dNadiaSept, null);
        boolean autoApprove = false;
        try { dNadiaSept.approuver(nadia); } catch (IllegalStateException e) { autoApprove = true; }
        check(autoApprove, "Nadia ne peut pas valider sa propre demande");
        omar.validerDemandeManager(dNadiaSept);
        check(dNadiaSept.getStatut() == StatutDemande.APPROUVEE, "Omar RH valide la demande de Nadia");

        DemandeAbsence dKarimNaiss = new DemandeAbsence(12, karim, TypeAbsence.NAISSANCE,
                LocalDate.of(2027, 9, 6), LocalDate.of(2027, 9, 6), omar.getDatesFeriees());
        boolean naissSans = false;
        try { karim.deposerDemande(dKarimNaiss, null); } catch (IllegalArgumentException e) { naissSans = true; }
        check(naissSans, "Naissance sans justificatif refusée");
        karim.deposerDemande(dKarimNaiss, new Justificatif(2, "Acte de naissance AN-22"));
        check(dKarimNaiss.consulterJustificatif(nadia).contains("AN-22")
                && dKarimNaiss.consulterJustificatif(omar).contains("AN-22"),
                "Justificatif consultable par manager et RH");

        DemandeAbsence dLeaDeces = new DemandeAbsence(13, lea, TypeAbsence.DECES,
                LocalDate.of(2027, 9, 7), LocalDate.of(2027, 9, 7), omar.getDatesFeriees());
        boolean decesSans = false;
        try { lea.deposerDemande(dLeaDeces, null); } catch (IllegalArgumentException e) { decesSans = true; }
        check(decesSans, "Décès sans justificatif refusé");
        lea.deposerDemande(dLeaDeces, new Justificatif(3, "Certificat décès CD-09"));
        System.out.println("Scénario 4 OK");

        // SCÉNARIO 5 : Optimisation automatique des demandes concurrentes (16-20 août 2027)
        LocalDate optD = LocalDate.of(2027, 8, 16);
        LocalDate optF = LocalDate.of(2027, 8, 20);
        DemandeAbsence dPaulOpt = new DemandeAbsence(14, paul, TypeAbsence.CONGE_PAYE, optD, optF, omar.getDatesFeriees());
        DemandeAbsence dKarimOpt = new DemandeAbsence(15, karim, TypeAbsence.CONGE_PAYE, optD, optF, omar.getDatesFeriees());
        DemandeAbsence dLeaOpt = new DemandeAbsence(16, lea, TypeAbsence.CONGE_PAYE, optD, optF, omar.getDatesFeriees());
        DemandeAbsence dSoniaOpt = new DemandeAbsence(17, sonia, TypeAbsence.CONGE_PAYE, optD, optF, omar.getDatesFeriees());
        paul.deposerDemande(dPaulOpt, null);
        karim.deposerDemande(dKarimOpt, null);
        lea.deposerDemande(dLeaOpt, null);
        sonia.deposerDemande(dSoniaOpt, null);

        Planification opt = nadia.lancerOptimisation(optD, optF);
        Planification fifo = nadia.comparerAvecOrdreArrivee(optD, optF);
        check(opt.obtenirDemandesAcceptees().size() == 1
                && opt.obtenirDemandesAcceptees().get(0).getEmploye().equals(sonia)
                && opt.getValeurTotale() == 40.0,
                "Optimisation accorde uniquement Sonia (valeur 40)");
        check(fifo.obtenirDemandesAcceptees().size() == 1
                && fifo.obtenirDemandesAcceptees().get(0).getEmploye().equals(paul)
                && fifo.getValeurTotale() == 5.0,
                "Ordre d'arrivée accorde uniquement Paul (valeur 5)");
        opt.validerPlanification(nadia);
        check(dSoniaOpt.getStatut() == StatutDemande.APPROUVEE
                && dLeaOpt.getStatut() == StatutDemande.REFUSEE
                && dKarimOpt.getStatut() == StatutDemande.REFUSEE
                && dPaulOpt.getStatut() == StatutDemande.REFUSEE,
                "Statuts mis à jour après validation de la planification");
        System.out.println("Scénario 5 OK");

        // SCÉNARIO 6 : Visualisation et statistiques (Juillet 2027)
        int joursCpJuillet = 0, joursMalJuillet = 0, joursOuvresJuillet = 0;
        for (LocalDate d = LocalDate.of(2027, 7, 1); !d.isAfter(LocalDate.of(2027, 7, 31)); d = d.plusDays(1)) {
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY
                    && !omar.getDatesFeriees().contains(d)) {
                joursOuvresJuillet++;
            }
        }
        for (Employe emp : support.getListEmp()) {
            for (DemandeAbsence d : emp.consulterDemandes()) {
                if (d.getStatut() == StatutDemande.APPROUVEE) {
                    for (LocalDate j : d.getJoursOuvres()) {
                        if (j.getYear() == 2027 && j.getMonthValue() == 7) {
                            if (d.getType() == TypeAbsence.CONGE_PAYE) joursCpJuillet++;
                            if (d.getType() == TypeAbsence.MALADIE) joursMalJuillet++;
                        }
                    }
                }
            }
        }
        double taux = ((joursCpJuillet + joursMalJuillet) * 100.0) / (support.getListEmp().size() * joursOuvresJuillet);
        check(joursCpJuillet == 8 && joursMalJuillet == 3 && joursOuvresJuillet == 22 && Math.abs(taux - 10.0) < 0.01,
                "Stats juillet 2027 : 8j CP, 3j Maladie, 22j ouvrés, taux 10%");
        check(karim.getSoldeConge() == 15 && lea.getSoldeConge() == 6, "Soldes : Karim 15, Léa 6");
        System.out.println("Scénario 6 OK");

        // SCÉNARIO 7 : Mise à jour et ré-optimisation
        lea.annulerDemande(dLeaAout.getId());
        check(lea.getSoldeConge() == 10 && dLeaAout.getStatut() == StatutDemande.ANNULEE,
                "Solde de Léa revenu à 10 et demande annulée");

        DemandeAbsence dKarim23 = new DemandeAbsence(18, karim, TypeAbsence.CONGE_PAYE,
                LocalDate.of(2027, 8, 23), LocalDate.of(2027, 8, 27), omar.getDatesFeriees());
        karim.deposerDemande(dKarim23, null);
        Planification opt2 = nadia.lancerOptimisation(LocalDate.of(2027, 8, 23), LocalDate.of(2027, 8, 27));
        opt2.validerPlanification(nadia);
        check(dKarim23.getStatut() == StatutDemande.APPROUVEE,
                "Demande de Karim du 23 au 27 août accordée après ré-optimisation");
        System.out.println("Scénario 7 OK");

        System.out.println("=== TOUS LES 7 SCÉNARIOS ONT RÉUSSI ===");
    }
}
