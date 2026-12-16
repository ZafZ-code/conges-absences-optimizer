package model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Collections;

/**
 * Demande d'absence déposée par un employé.
 *
 * Associations du diagramme de classes :
 *  - Employe "dépose" DemandeAbsence : la demande connaît l'employé qui l'a déposée ;
 *  - DemandeAbsence <>-- Justificatif (composition) : c'est la demande qui crée son justificatif ;
 *  - TypeAbsence et StatutDemande : énumérations.
 *
 * Cycle de vie : voir StatutDemande.
 */
public class DemandeAbsence {

    /** Points ajoutés au score quand c'est le tour de l'employé dans la rotation. */
    private static final int BONUS_ROTATION = 5;
    /** L'ancienneté est plafonnée à 10 ans dans le score de priorité. */
    private static final int ANCIENNETE_MAX = 10;

    private int id;
    private LocalDate dateDebut;
    private LocalDate dateFin;
    private TypeAbsence type;
    private StatutDemande statut;
    private int nombreJours;
    private LocalDate dateCreation;
    private double scorePriorite;

    private final Employe employe;      // association "dépose"
    private Justificatif justificatif;  // composition (0 ou 1 justificatif)
    private int joursDecomptes;         // jours retirés du solde par approuver(), rendus par annuler()

    /**
     * Crée une demande EN_ATTENTE datée d'aujourd'hui.
     * La durée est calculée tout de suite (hors week-ends) ;
     * appeler calculerDuree(joursFeries) pour exclure aussi les jours fériés.
     */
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

    // ------------------------------------------------------------------
    // Getters
    // ------------------------------------------------------------------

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

    // ------------------------------------------------------------------
    // Setters
    // (nombreJours et scorePriorite n'ont pas de setter :
    //  ils sont calculés par calculerDuree() et calculerScore())
    // ------------------------------------------------------------------

    public void setId(int id) {
        this.id = id;
    }

    /**
     * Change directement le statut (utilisé par Manager et RessourceHumaine).
     * Contrairement à approuver(), refuser() et annuler(), cette méthode
     * ne contrôle pas les transitions et ne touche pas au solde de l'employé.
     */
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

    /** Modifie la période demandée (demande en attente uniquement) et recalcule la durée hors week-ends. */
    public void modifierDates(LocalDate dateDebut, LocalDate dateFin) {
        exigerEnAttente("modifier ses dates");
        validerDates(dateDebut, dateFin);
        this.dateDebut = dateDebut;
        this.dateFin = dateFin;
        this.nombreJours = compterJoursOuvres(Collections.emptySet());
    }

    // ------------------------------------------------------------------
    // Méthodes du diagramme de classes
    // ------------------------------------------------------------------

    /**
     * Calcule le nombre de jours ouvrés de l'absence (dateDebut et dateFin incluses) :
     * les samedis, les dimanches et les jours fériés ne sont pas comptés.
     */
    public int calculerDuree(Collection<LocalDate> joursFeries) {
        this.nombreJours = compterJoursOuvres(joursFeries);
        return nombreJours;
    }

    /** Durée sans tenir compte des jours fériés. */
    public int calculerDuree() {
        return calculerDuree(Collections.emptySet());
    }

    /**
     * Score de priorité utilisé pour départager les demandes concurrentes :
     * 5 points si c'est le tour de l'employé dans la rotation
     * + son ancienneté en années (plafonnée à 10).
     */
    public double calculerScore(boolean rotation) {
        int bonusRotation = rotation ? BONUS_ROTATION : 0;
        int anciennete = Math.min(employe.getAnciennte(), ANCIENNETE_MAX);
        this.scorePriorite = bonusRotation + anciennete;
        return scorePriorite;
    }

    /**
     * Approuve une demande en attente.
     * Pour un congé payé, les jours sont retirés du solde de l'employé.
     *
     * @throws IllegalStateException si la demande n'est pas en attente ou si le solde est insuffisant
     */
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

    /**
     * Refuse une demande en attente.
     *
     * @throws IllegalStateException si la demande n'est pas en attente
     */
    public void refuser() {
        exigerEnAttente("être refusée");
        statut = StatutDemande.REFUSEE;
    }

    /**
     * Annule une demande en attente ou approuvée.
     * Les jours retirés du solde lors de l'approbation sont rendus à l'employé.
     *
     * @throws IllegalStateException si la demande est déjà refusée ou annulée
     */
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

    /**
     * Vérifie que l'employé a assez de jours de congé.
     * Seuls les types décomptés du solde (congé payé) sont concernés.
     */
    public boolean verifierSolde() {
        if (!type.isDecompteDuSolde()) {
            return true;
        }
        return employe.getSoldeConge() >= nombreJours;
    }

    /**
     * Vérifie le délai de prévenance : la demande doit être déposée au moins
     * type.getDelaiPrevenanceJours() jours avant le début de l'absence (7 jours pour un congé payé).
     * Les types sans délai (maladie, naissance, décès) peuvent être déclarés après coup.
     */
    public boolean verifierDelai() {
        int delaiExige = type.getDelaiPrevenanceJours();
        if (delaiExige == 0) {
            return true;
        }
        long joursAvantDebut = ChronoUnit.DAYS.between(dateCreation, dateDebut);
        return joursAvantDebut >= delaiExige;
    }

    /**
     * Vérifie que la demande ne chevauche aucune autre demande active
     * (en attente ou approuvée) du même employé.
     *
     * @return true si aucun chevauchement (vérification réussie), false sinon
     */
    public boolean verifierChevauchement() {
        for (DemandeAbsence autre : employe.consulterDemandes()) {
            if (autre != this && autre.getStatut().estActive() && chevauche(autre)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Justificatif (composition)
    // ------------------------------------------------------------------

    /** Vérifie que le justificatif exigé par le type d'absence a bien été fourni. */
    public boolean verifierJustificatif() {
        return !type.isJustificatifObligatoire() || justificatif != null;
    }

    /**
     * Composition : c'est la demande qui crée son justificatif.
     * Un nouvel appel remplace le justificatif précédent.
     */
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

    // ------------------------------------------------------------------
    // Méthodes privées
    // ------------------------------------------------------------------

    /** Compte les jours du lundi au vendredi entre dateDebut et dateFin (incluses), hors jours fériés. */
    private int compterJoursOuvres(Collection<LocalDate> joursFeries) {
        int compteur = 0;
        LocalDate jour = dateDebut;
        while (!jour.isAfter(dateFin)) { // tant que jour n'est pas après dateFin (dateFin incluse)
            DayOfWeek j = jour.getDayOfWeek();
            boolean weekend = (j == DayOfWeek.SATURDAY || j == DayOfWeek.SUNDAY);
            boolean ferie = joursFeries != null && joursFeries.contains(jour);
            if (!weekend && !ferie) {
                compteur++;
            }
            jour = jour.plusDays(1); // passage au jour suivant
        }
        return compteur;
    }

    /** Deux périodes se chevauchent si chacune commence avant (ou le jour où) l'autre se termine. */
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
