package model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

public class optimisateurDemandes {

    public void calculerPriorites(Collection<DemandeAbsence> demandes) {
        for (DemandeAbsence demande : demandes) {
            demande.calculerScore();
        }
    }

    public Map<DemandeAbsence, Equipe> trierDemandes(Map<DemandeAbsence, Equipe> ld) {
        // Les scores doivent être à jour avant le tri
        calculerPriorites(ld.keySet());
        // Trier les demandes concurrentes par priorité décroissante
        TreeMap<DemandeAbsence, Equipe> sortedMap = new TreeMap<>(new ComparerPriorite());
        sortedMap.putAll(ld);
        return sortedMap;
    }

    // Vrai si toutes ces demandes peuvent être accordées ensemble :
    // solde suffisant et effectif minimal respecté chaque jour ouvré
    public boolean verifierContraintes(Collection<DemandeAbsence> accordees,
                                       Map<DemandeAbsence, Equipe> demandesEquipe) {
        Map<Equipe, Map<LocalDate, Integer>> absents = new HashMap<>();
        Map<Employe, Integer> joursDemandes = new HashMap<>();
        for (DemandeAbsence demande : accordees) {
            Employe employe = demande.getEmploye();
            if (demande.getType().isDecompteDuSolde()
                    && joursDemandes.merge(employe, demande.getNombreJours(), Integer::sum) > employe.getSoldeConge()) {
                return false;
            }
            Equipe equipe = demandesEquipe.get(demande);
            Map<LocalDate, Integer> absentsParJour = absents.computeIfAbsent(equipe, e -> new HashMap<>());
            for (LocalDate jour : demande.getJoursOuvres()) {
                int nouveauxAbsents = absentsParJour.merge(jour, 1, Integer::sum);
                if (equipe.calculerEffectifPresent(jour) - nouveauxAbsents < equipe.getEffectifMinimal()) {
                    return false;
                }
            }
        }
        return true;
    }

    // Propose une planification : le statut des demandes ne change pas,
    // c'est le manager qui valide ensuite la proposition
    public Planification genererPlanification(Map<DemandeAbsence, Equipe> demandesEquipe) {
        // 1. Algorithme glouton : traiter les demandes dans l'ordre de priorité
        Planification planning = accorderDansLOrdre(trierDemandes(demandesEquipe).keySet(), demandesEquipe);

        // 2. Recherche locale
        ameliorerParRechercheLocale(planning, demandesEquipe);

        // 3. Recherche tabou, qui renvoie la meilleure planification trouvée
        return rechercheTabou(planning, demandesEquipe);
    }

    // Traitement des mêmes demandes par ordre d'arrivée, pour comparer les valeurs totales
    public Planification comparerAvecOrdreArrivee(Map<DemandeAbsence, Equipe> demandesEquipe) {
        calculerPriorites(demandesEquipe.keySet());
        List<DemandeAbsence> ordreArrivee = new ArrayList<>(demandesEquipe.keySet());
        ordreArrivee.sort(Comparator.comparing(DemandeAbsence::getDateCreation)
                .thenComparingInt(DemandeAbsence::getId));
        return accorderDansLOrdre(ordreArrivee, demandesEquipe);
    }

    // Accorder chaque demande tant que les contraintes restent respectées
    private Planification accorderDansLOrdre(Collection<DemandeAbsence> ordre,
                                             Map<DemandeAbsence, Equipe> demandesEquipe) {
        Planification planning = new Planification();
        planning.setDateGeneration(new Date());
        List<DemandeAbsence> acceptees = new ArrayList<>();
        for (DemandeAbsence demande : ordre) {
            if (demande.getStatut() != StatutDemande.EN_ATTENTE) {
                continue;
            }
            acceptees.add(demande);
            if (verifierContraintes(acceptees, demandesEquipe)) {
                planning.retenirDemande(demande);
            } else {
                acceptees.remove(acceptees.size() - 1);
                planning.ecarterDemande(demande);
            }
        }
        planning.calculerValeurTotale();
        return planning;
    }

    /*
     * Amélioration par recherche locale: échanger une demande accordée contre
     * une ou plusieurs demandes refusées si la valeur totale augmente.
     */
    public void ameliorerParRechercheLocale(Planification planning, Map<DemandeAbsence, Equipe> demandesEquipe) {
        boolean amelioration;
        do {
            amelioration = false;
            double valeurActuelle = planning.calculerValeurTotale();
            List<DemandeAbsence> refusees = planning.obtenirDemandesRefusees();
            refusees.sort(Comparator.comparingDouble(this::valeur).reversed());
            // Examiner chaque demande acceptée
            for (DemandeAbsence acceptee : planning.obtenirDemandesAcceptees()) {
                List<DemandeAbsence> essai = planning.obtenirDemandesAcceptees();
                essai.remove(acceptee);
                List<DemandeAbsence> entrantes = new ArrayList<>();
                // Mettre à sa place toutes les demandes refusées qui peuvent entrer
                for (DemandeAbsence refusee : refusees) {
                    essai.add(refusee);
                    if (verifierContraintes(essai, demandesEquipe)) {
                        entrantes.add(refusee);
                    } else {
                        essai.remove(essai.size() - 1);
                    }
                }
                double nouvelleValeur = valeurActuelle - valeur(acceptee);
                for (DemandeAbsence entrante : entrantes) {
                    nouvelleValeur += valeur(entrante);
                }
                // Si la valeur totale augmente, garder l'échange
                if (nouvelleValeur > valeurActuelle) {
                    planning.ecarterDemande(acceptee);
                    for (DemandeAbsence entrante : entrantes) {
                        planning.retenirDemande(entrante);
                    }
                    amelioration = true;
                    break;
                }
            }
        } while (amelioration);
        planning.calculerValeurTotale();
    }

    public Planification rechercheTabou(Planification initiale, Map<DemandeAbsence, Equipe> demandesEquipe) {
        // Paramètres de la recherche tabou
        int maxIterations = 100;
        int tailleTabou = 10;
        List<String> listeTabou = new ArrayList<>();
        Planification courante = initiale;
        Planification meilleure = initiale;
        double meilleurScore = meilleure.calculerValeurTotale();
        // Recherche tabou
        for (int i = 0; i < maxIterations; i++) {
            Planification meilleurVoisin = null;
            String meilleurMouvement = null;
            double meilleurScoreVoisin = Double.NEGATIVE_INFINITY;
            // Générer les voisins de la solution courante
            List<Planification> voisins = genererVoisins(courante, demandesEquipe);
            for (Planification voisin : voisins) {
                double score = voisin.calculerValeurTotale();
                String mouvement = identifierMouvement(courante, voisin);
                boolean tabou = listeTabou.contains(mouvement);
                // Critère d'aspiration
                if (tabou && score <= meilleurScore) {
                    continue;
                }
                // Choisir le meilleur voisin
                if (score > meilleurScoreVoisin) {
                    meilleurVoisin = voisin;
                    meilleurMouvement = mouvement;
                    meilleurScoreVoisin = score;
                }
            }
            // Aucun voisin admissible
            if (meilleurVoisin == null) {
                break;
            }
            // Effectuer le mouvement
            courante = meilleurVoisin;
            // Ajouter le mouvement dans la liste tabou
            listeTabou.add(meilleurMouvement);
            // Limiter la taille de la liste tabou
            if (listeTabou.size() > tailleTabou) {
                listeTabou.remove(0);
            }
            // Actualiser la meilleure solution
            if (meilleurScoreVoisin > meilleurScore) {
                meilleure = courante;
                meilleurScore = meilleurScoreVoisin;
            }
        }
        return meilleure;
    }
    // Son principe est de conserver une liste tabou (Tabu List) qui mémorise
    // temporairement les mouvements déjà effectués pour éviter de revenir
    // constamment aux mêmes solutions.
    // Fonctionnement
    // 1. Commencer avec une planification initiale.
    // 2. Générer plusieurs solutions voisines.
    // 3. Choisir le meilleur mouvement possible.
    // 4. Ajouter le mouvement effectué dans la liste tabou.
    // 5. Interdire temporairement les mouvements inverses ou répétitifs.
    // 6. Continuer jusqu'à atteindre un nombre maximal d'itérations ou une limite
    // de stagnation.

    // Voisins : retirer une demande accordée, en ajouter une refusée, ou échanger les deux
    private List<Planification> genererVoisins(Planification courante, Map<DemandeAbsence, Equipe> demandesEquipe) {
        List<Planification> voisins = new ArrayList<>();
        List<DemandeAbsence> acceptees = courante.obtenirDemandesAcceptees();
        List<DemandeAbsence> refusees = courante.obtenirDemandesRefusees();
        for (DemandeAbsence sortante : acceptees) {
            ajouterVoisin(voisins, courante, sortante, null, demandesEquipe);
        }
        for (DemandeAbsence entrante : refusees) {
            ajouterVoisin(voisins, courante, null, entrante, demandesEquipe);
            for (DemandeAbsence sortante : acceptees) {
                ajouterVoisin(voisins, courante, sortante, entrante, demandesEquipe);
            }
        }
        return voisins;
    }

    private void ajouterVoisin(List<Planification> voisins, Planification courante, DemandeAbsence sortante,
                               DemandeAbsence entrante, Map<DemandeAbsence, Equipe> demandesEquipe) {
        List<DemandeAbsence> acceptees = courante.obtenirDemandesAcceptees();
        if (sortante != null) {
            acceptees.remove(sortante);
        }
        if (entrante != null) {
            acceptees.add(entrante);
            if (!verifierContraintes(acceptees, demandesEquipe)) {
                return;
            }
        }
        Planification voisin = new Planification(courante.getId(), courante.getDateDebut(),
                courante.getDateFin(), courante.getDateGeneration());
        for (DemandeAbsence demande : courante.getDemandes()) {
            voisin.ajouterDemande(demande);
        }
        for (DemandeAbsence demande : acceptees) {
            voisin.retenirDemande(demande);
        }
        voisins.add(voisin);
    }

    // Un mouvement et son inverse ont le même nom : les id des demandes qui changent de côté
    private String identifierMouvement(Planification avant, Planification apres) {
        List<DemandeAbsence> accepteesAvant = avant.obtenirDemandesAcceptees();
        List<DemandeAbsence> accepteesApres = apres.obtenirDemandesAcceptees();
        TreeSet<Integer> changements = new TreeSet<>();
        for (DemandeAbsence demande : avant.getDemandes()) {
            if (accepteesAvant.contains(demande) != accepteesApres.contains(demande)) {
                changements.add(demande.getId());
            }
        }
        return changements.toString();
    }

    private double valeur(DemandeAbsence demande) {
        return demande.getScorePriorite() * demande.getNombreJours();
    }
}
