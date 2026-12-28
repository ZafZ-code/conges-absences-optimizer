package model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class Planification {

    private int id;
    private LocalDate dateDebut;
    private LocalDate dateFin;
    private double valeurTotale;
    private Date dateGeneration;


    private List<DemandeAbsence> demandes;
    // Demandes que l'optimisation propose d'accorder (leur statut reste en attente)
    private final Set<DemandeAbsence> retenues = new HashSet<>();


    public Planification() {
        this.demandes = new ArrayList<>();
    }

    public Planification(int id, LocalDate dateDebut, LocalDate dateFin, Date dateGeneration) {
        this.id = id;
        this.dateDebut = dateDebut;
        this.dateFin = dateFin;
        this.dateGeneration = dateGeneration;
        this.demandes = new ArrayList<>();
    }


    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public LocalDate getDateDebut() {
        return dateDebut;
    }

    public void setDateDebut(LocalDate dateDebut) {
        this.dateDebut = dateDebut;
    }

    public LocalDate getDateFin() {
        return dateFin;
    }

    public void setDateFin(LocalDate dateFin) {
        this.dateFin = dateFin;
    }

    public double getValeurTotale() {
        return valeurTotale;
    }

    public void setValeurTotale(double valeurTotale) {
        this.valeurTotale = valeurTotale;
    }

    public Date getDateGeneration() {
        return dateGeneration;
    }

    public void setDateGeneration(Date dateGeneration) {
        this.dateGeneration = dateGeneration;
    }

    public List<DemandeAbsence> getDemandes() {
        return demandes;
    }

    public void setDemandes(List<DemandeAbsence> demandes) {
        this.demandes = demandes;
    }

  

    public double calculerValeurTotale() {
        double total = 0;
        for (DemandeAbsence demande : obtenirDemandesAcceptees()) {
            total += demande.getScorePriorite() * demande.getNombreJours();
        }
        this.valeurTotale = total;
        return total;
    }


    public List<DemandeAbsence> obtenirDemandesAcceptees() {
        List<DemandeAbsence> acceptees = new ArrayList<>();
        for (DemandeAbsence demande : demandes) {
            if (estAcceptee(demande)) {
                acceptees.add(demande);
            }
        }
        return acceptees;
    }


    public List<DemandeAbsence> obtenirDemandesRefusees() {
        List<DemandeAbsence> refusees = new ArrayList<>();
        for (DemandeAbsence demande : demandes) {
            if (!estAcceptee(demande) && demande.getStatut() != StatutDemande.ANNULEE) {
                refusees.add(demande);
            }
        }
        return refusees;
    }


    // Le manager valide la proposition : les demandes retenues sont approuvées, les autres refusées
    public void validerPlanification(Manager manager) {
        if (manager == null || manager.getEquipe() == null) {
            throw new IllegalArgumentException("Le manager et son équipe sont obligatoires.");
        }
        if (demandes == null || demandes.isEmpty()) {
            throw new IllegalStateException("Impossible de valider une planification sans demandes.");
        }
        if (dateDebut == null || dateFin == null) {
            throw new IllegalStateException("Les dates de la planification sont obligatoires.");
        }
        if (dateDebut.isAfter(dateFin)) {
            throw new IllegalArgumentException("La date de début doit être avant la date de fin.");
        }
        // Tout vérifier avant de modifier la première demande
        Map<DemandeAbsence, Equipe> demandesEquipe = new HashMap<>();
        for (DemandeAbsence demande : demandes) {
            if (!manager.getEquipe().getListEmp().contains(demande.getEmploye())) {
                throw new IllegalStateException("Une demande ne concerne pas l'équipe de ce manager.");
            }
            if (demande.getStatut() != StatutDemande.EN_ATTENTE) {
                throw new IllegalStateException("Une demande a déjà été traitée : relancez l'optimisation.");
            }
            demandesEquipe.put(demande, manager.getEquipe());
        }
        List<DemandeAbsence> acceptees = obtenirDemandesAcceptees();
        List<DemandeAbsence> refusees = obtenirDemandesRefusees();
        if (!new optimisateurDemandes().verifierContraintes(acceptees, demandesEquipe)) {
            throw new IllegalStateException("Les soldes ou l'effectif ont changé : relancez l'optimisation.");
        }
        for (DemandeAbsence demande : acceptees) {
            demande.approuver(manager);
        }
        for (DemandeAbsence demande : refusees) {
            demande.refuser(manager);
        }
        calculerValeurTotale();
    }


    public void retenirDemande(DemandeAbsence demande) {
        ajouterDemande(demande);
        retenues.add(demande);
    }


    public void ecarterDemande(DemandeAbsence demande) {
        ajouterDemande(demande);
        retenues.remove(demande);
    }


    private boolean estAcceptee(DemandeAbsence demande) {
        return demande.getStatut() == StatutDemande.APPROUVEE
                || (demande.getStatut() == StatutDemande.EN_ATTENTE && retenues.contains(demande));
    }


    public void ajouterDemande(DemandeAbsence demande) {
        if (demande != null && !demandes.contains(demande)) {
            demandes.add(demande);
        }
    }

    @Override
    public String toString() {
        return "Planification{id=" + id
                + ", dateDebut=" + dateDebut
                + ", dateFin=" + dateFin
                + ", valeurTotale=" + valeurTotale
                + ", nbDemandes=" + (demandes != null ? demandes.size() : 0)
                + "}";
    }
}
