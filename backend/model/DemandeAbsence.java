package model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
        this(id, employe, type, dateDebut, dateFin, Collections.emptySet());
    }

    public DemandeAbsence(int id, Employe employe, TypeAbsence type,
                          LocalDate dateDebut, LocalDate dateFin, Collection<LocalDate> joursFeries) {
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
        enregistrerJoursFeries(joursFeries);
        calculerJoursOuvres();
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

    public List<LocalDate> getJoursOuvres() {
        return Collections.unmodifiableList(joursOuvres);
    }

    public List<LocalDate> getJoursOuvres() {
        return Collections.unmodifiableList(joursOuvres);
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
        calculerJoursOuvres();
    }

    public int calculerDuree(Collection<LocalDate> joursFeries) {
        enregistrerJoursFeries(joursFeries);
        return calculerDuree();
    }

    public int calculerDuree() {
        calculerJoursOuvres();
        return nombreJours;
    }

    public int calculerRotation() {
        YearMonth memeMoisAnDernier = YearMonth.from(dateDebut).minusYears(1);
        LocalDate debutMois = memeMoisAnDernier.atDay(1);
        LocalDate finMois = memeMoisAnDernier.atEndOfMonth();
        for (DemandeAbsence autre : employe.consulterDemandes()) {
            if (autre != this
                    && autre.statut == StatutDemande.APPROUVEE
                    && !autre.type.estDeclaration()
                    && !autre.dateDebut.isAfter(finMois)
                    && !autre.dateFin.isBefore(debutMois)) {
                return 0;
            }
        }
        return 1;
    }

    public double calculerScore() {
        int anciennete = Math.min(employe.getAnciennete(), ANCIENNETE_MAX);
        this.scorePriorite = BONUS_ROTATION * calculerRotation() + anciennete;
        return scorePriorite;
    }

    public void approuver(Manager manager) {
        exigerManagerAutorise(manager);
        enregistrerApprobation();
    }

    public void approuver(RessourceHumaine rh) {
        exigerRh(rh);
        enregistrerApprobation();
    }

    public void refuser(Manager manager) {
        exigerManagerAutorise(manager);
        enregistrerRefus();
    }

    public void refuser(RessourceHumaine rh) {
        exigerRh(rh);
        enregistrerRefus();
    }

    public void annuler() {
        if (!statut.estActive()) {
            throw new IllegalStateException(
                    "Une demande " + statut.getLibelle().toLowerCase() + " ne peut pas être annulée");
        }
        if (statut == StatutDemande.APPROUVEE && type.isDecompteDuSolde()) {
            if (dateDebut.isBefore(LocalDate.now())) {
                throw new IllegalStateException("Un " + type.getLibelle().toLowerCase()
                        + " déjà commencé ne peut pas être annulé : ses jours ont déjà été pris");
            }
            employe.setSoldeConge(employe.getSoldeConge() + nombreJours);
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
        if (type.isDeclarableApresCoup()) {
            return true;
        }
        return ChronoUnit.DAYS.between(dateCreation, dateDebut) >= type.getDelaiPrevenanceJours();
    }

    public boolean verifierChevauchement() {
        return trouverChevauchement() == null;
    }

    public boolean verifierJustificatif() {
        return !type.isJustificatifObligatoire() || justificatif != null;
    }

    public Justificatif ajouterJustificatif(int idJustificatif, String reference) {
        return ajouterJustificatif(idJustificatif, reference, LocalDate.now());
    }

    public Justificatif ajouterJustificatif(int idJustificatif, String reference, LocalDate dateFourniture) {
        this.justificatif = new Justificatif(idJustificatif, reference, dateFourniture);
        return justificatif;
    }

    public String consulterJustificatif(Manager manager) {
        if (!estManagerDeLEquipe(manager)) {
            throw new IllegalStateException(
                    "Seuls le manager de l'équipe et les RH peuvent consulter le justificatif");
        }
        return lireJustificatif();
    }

    public String consulterJustificatif(RessourceHumaine rh) {
        exigerRh(rh);
        return lireJustificatif();
    }

    public String consulterMotif(Utilisateur lecteur) {
        boolean autorise = !type.isMotifConfidentiel()
                || employe.equals(lecteur)
                || (lecteur != null && lecteur.getRole() == Role.RESSOURCE_HUMAINE);
        return autorise ? type.getLibelle() : "Absent";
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

    private void enregistrerJoursFeries(Collection<LocalDate> jours) {
        joursFeries.clear();
        if (jours != null) {
            joursFeries.addAll(jours);
        }
    }

    private void calculerJoursOuvres() {
        List<LocalDate> jours = new ArrayList<>();
        LocalDate jour = dateDebut;
        while (!jour.isAfter(dateFin)) {
            DayOfWeek j = jour.getDayOfWeek();
            boolean weekend = (j == DayOfWeek.SATURDAY || j == DayOfWeek.SUNDAY);
            if (!weekend && !joursFeries.contains(jour)) {
                jours.add(jour);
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
