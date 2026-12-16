package model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Collections;

public class DemandeAbsence {

    private static final int BONUS_ROTATION = 5;
    private static final int ANCIENNETE_MAX = 10;

    private int id;
    private LocalDate dateDebut;
    private LocalDate dateFin;
    private TypeAbsence type;
    private StatutDemande statut;
    private int nombreJours;
    private LocalDate dateCreation;
    private double scorePriorite;

    private final Employe employe;
    private Justificatif justificatif;
    private int joursDecomptes;

    public DemandeAbsence(int id, Employe employe, TypeAbsence type,
                          LocalDate dateDebut, LocalDate dateFin) {
        if (employe == null) {
            throw new IllegalArgumentException("L'employé qui dépose la demande est obligatoire");
        }
        validerDates(dateDebut, dateFin);

        this.id = id;
        this.employe = employe;
        this.type = validerType(type);
        this.dateDebut = dateDebut;
        this.dateFin = dateFin;
        this.statut = StatutDemande.EN_ATTENTE;
        this.dateCreation = LocalDate.now();
        this.nombreJours = compterJoursOuvres(Collections.emptySet());
    }

    public int getId() {
        return id;
    }

    public LocalDate getDateDebut() {
        return dateDebut;
    }

    public LocalDate getDateFin() {
        return dateFin;
    }

    public TypeAbsence getType() {
        return type;
    }

    public StatutDemande getStatut() {
        return statut;
    }

    public int getNombreJours() {
        return nombreJours;
    }

    public LocalDate getDateCreation() {
        return dateCreation;
    }

    public double getScorePriorite() {
        return scorePriorite;
    }

    public Employe getEmploye() {
        return employe;
    }

    public Justificatif getJustificatif() {
        return justificatif;
    }

    public void setId(int id) {
        this.id = id;
    }

    public void setStatut(StatutDemande statut) {
        if (statut == null) {
            throw new IllegalArgumentException("Le statut est obligatoire");
        }
        this.statut = statut;
    }

    public void setType(TypeAbsence type) {
        exigerEnAttente("modifier son type");
        this.type = validerType(type);
    }

    public void setDateCreation(LocalDate dateCreation) {
        if (dateCreation == null) {
            throw new IllegalArgumentException("La date de création est obligatoire");
        }
        this.dateCreation = dateCreation;
    }

    public void modifierDates(LocalDate dateDebut, LocalDate dateFin) {
        exigerEnAttente("modifier ses dates");
        validerDates(dateDebut, dateFin);
        this.dateDebut = dateDebut;
        this.dateFin = dateFin;
        this.nombreJours = compterJoursOuvres(Collections.emptySet());
    }

    public int calculerDuree(Collection<LocalDate> joursFeries) {
        this.nombreJours = compterJoursOuvres(joursFeries);
        return nombreJours;
    }

    public int calculerDuree() {
        return calculerDuree(Collections.emptySet());
    }

    public double calculerScore(boolean rotation) {
        int bonusRotation = rotation ? BONUS_ROTATION : 0;
        int anciennete = Math.min(employe.getAnciennte(), ANCIENNETE_MAX);
        this.scorePriorite = bonusRotation + anciennete;
        return scorePriorite;
    }

    public void approuver() {
        exigerEnAttente("être approuvée");
        if (!verifierSolde()) {
            throw new IllegalStateException("Solde insuffisant : " + employe.getSoldeConge()
                    + " jour(s) disponible(s), " + nombreJours + " demandé(s)");
        }
        if (type.isDecompteDuSolde()) {
            employe.setSoldeConge(employe.getSoldeConge() - nombreJours);
            joursDecomptes = nombreJours;
        }
        statut = StatutDemande.APPROUVEE;
    }

    public void refuser() {
        exigerEnAttente("être refusée");
        statut = StatutDemande.REFUSEE;
    }

    public void annuler() {
        if (!statut.estActive()) {
            throw new IllegalStateException(
                    "Une demande " + statut.getLibelle().toLowerCase() + " ne peut pas être annulée");
        }
        if (joursDecomptes > 0) {
            employe.setSoldeConge(employe.getSoldeConge() + joursDecomptes);
            joursDecomptes = 0;
        }
        statut = StatutDemande.ANNULEE;
    }

    public boolean verifierSolde() {
        if (!type.isDecompteDuSolde()) {
            return true;
        }
        return employe.getSoldeConge() >= nombreJours;
    }

    public boolean verifierDelai() {
        int delaiExige = type.getDelaiPrevenanceJours();
        if (delaiExige == 0) {
            return true;
        }
        long joursAvantDebut = ChronoUnit.DAYS.between(dateCreation, dateDebut);
        return joursAvantDebut >= delaiExige;
    }

    public boolean verifierChevauchement() {
        for (DemandeAbsence autre : employe.consulterDemandes()) {
            if (autre != this && autre.getStatut().estActive() && chevauche(autre)) {
                return false;
            }
        }
        return true;
    }

    public boolean verifierJustificatif() {
        return !type.isJustificatifObligatoire() || justificatif != null;
    }

    public Justificatif ajouterJustificatif(int idJustificatif, String reference) {
        this.justificatif = new Justificatif(idJustificatif, reference);
        return justificatif;
    }

    @Override
    public String toString() {
        return "DemandeAbsence{id=" + id
                + ", employe=" + employe.getMatricule()
                + ", type=" + type
                + ", du " + dateDebut + " au " + dateFin
                + ", nombreJours=" + nombreJours
                + ", statut=" + statut
                + ", scorePriorite=" + scorePriorite
                + "}";
    }

    private int compterJoursOuvres(Collection<LocalDate> joursFeries) {
        int compteur = 0;
        LocalDate jour = dateDebut;
        while (!jour.isAfter(dateFin)) {
            DayOfWeek j = jour.getDayOfWeek();
            boolean weekend = (j == DayOfWeek.SATURDAY || j == DayOfWeek.SUNDAY);
            boolean ferie = joursFeries != null && joursFeries.contains(jour);
            if (!weekend && !ferie) {
                compteur++;
            }
            jour = jour.plusDays(1);
        }
        return compteur;
    }

    private boolean chevauche(DemandeAbsence autre) {
        return !dateDebut.isAfter(autre.dateFin) && !dateFin.isBefore(autre.dateDebut);
    }

    private void exigerEnAttente(String action) {
        if (statut != StatutDemande.EN_ATTENTE) {
            throw new IllegalStateException("La demande doit être en attente pour " + action
                    + " (statut actuel : " + statut.getLibelle() + ")");
        }
    }

    private static TypeAbsence validerType(TypeAbsence type) {
        if (type == null) {
            throw new IllegalArgumentException("Le type d'absence est obligatoire");
        }
        return type;
    }

    private static void validerDates(LocalDate dateDebut, LocalDate dateFin) {
        if (dateDebut == null || dateFin == null) {
            throw new IllegalArgumentException("Les dates de début et de fin sont obligatoires");
        }
        if (dateFin.isBefore(dateDebut)) {
            throw new IllegalArgumentException("La date de fin est avant la date de début");
        }
    }
}
