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
    public static final int DUREE_MAX_CONGE_PAYE = 15;
    private static final int MARGE_RECHERCHE_JOURS = 366;
    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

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
    private final Set<LocalDate> joursFeries = new HashSet<>();
    private List<LocalDate> joursOuvres = new ArrayList<>();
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

    public Justificatif getJustificatif() {
        return justificatif;
    }

    public int getJoursDecomptes() {
        return joursDecomptes;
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

    public void setJoursDecomptes(int joursDecomptes) {
        this.joursDecomptes = joursDecomptes;
    }

    public void setScorePriorite(double scorePriorite) {
        this.scorePriorite = scorePriorite;
    }

    public void setJustificatif(Justificatif justificatif) {
        this.justificatif = justificatif;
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

    public List<String> detecterConflits() {
        List<String> conflits = new ArrayList<>();
        if (!verifierSolde()) {
            conflits.add(messageSoldeInsuffisant());
        }
        DemandeAbsence autre = trouverChevauchement();
        if (autre != null) {
            conflits.add("Chevauchement avec une autre absence : demande du "
                    + autre.dateDebut.format(FORMAT_DATE) + " au " + autre.dateFin.format(FORMAT_DATE));
        }
        if (!verifierDelai()) {
            if (type.getDelaiPrevenanceJours() > 0) {
                conflits.add("Délai de prévenance de " + type.getDelaiPrevenanceJours() + " jours non respecté");
            } else {
                conflits.add("Délai non respecté : un " + type.getLibelle().toLowerCase()
                        + " ne peut pas être demandé après coup");
            }
        }
        if (!verifierJustificatif()) {
            conflits.add("Justificatif manquant : obligatoire pour une absence de type " + type.getLibelle());
        }
        if (type == TypeAbsence.CONGE_PAYE && nombreJours > DUREE_MAX_CONGE_PAYE) {
            conflits.add("Durée maximale dépassée : un congé payé ne peut pas dépasser "
                    + DUREE_MAX_CONGE_PAYE + " jours ouvrés consécutifs (" + nombreJours + " demandés)");
        }
        return conflits;
    }

    public LocalDate[] proposerDatesAlternatives(Equipe equipe, Collection<LocalDate> feries) {
        if (equipe == null) {
            throw new IllegalArgumentException("L'équipe est obligatoire pour proposer des dates alternatives");
        }
        if (nombreJours == 0 || type.estDeclaration()
                || equipe.getListEmp().size() <= equipe.getEffectifMinimal()) {
            return null;
        }
        Set<LocalDate> jours = new HashSet<>(feries == null ? joursFeries : feries);
        LocalDate aujourdhui = LocalDate.now();
        LocalDate auPlusTot = (dateCreation.isAfter(aujourdhui) ? dateCreation : aujourdhui)
                .plusDays(type.getDelaiPrevenanceJours());
        LocalDate limite = finDesAbsencesPrevues(equipe, auPlusTot).plusDays(MARGE_RECHERCHE_JOURS);
        for (int ecart = 1; !dateDebut.plusDays(ecart).isAfter(limite); ecart++) {
            for (LocalDate debut : List.of(dateDebut.plusDays(ecart), dateDebut.minusDays(ecart))) {
                if (debut.isBefore(auPlusTot)) {
                    continue;
                }
                List<LocalDate> periode = joursOuvresDepuis(debut, jours);
                if (periode != null && periodeCouverte(periode, equipe)) {
                    return new LocalDate[]{periode.get(0), periode.get(periode.size() - 1)};
                }
            }
        }
        return null;
    }

    public Justificatif ajouterJustificatif(int idJustificatif, String reference) {
        this.justificatif = new Justificatif(idJustificatif, reference);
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

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof DemandeAbsence)) return false;
        DemandeAbsence other = (DemandeAbsence) obj;
        return id > 0 && id == other.id;
    }

    @Override
    public int hashCode() {
        return id > 0 ? Integer.hashCode(id) : super.hashCode();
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
        this.joursOuvres = jours;
        this.nombreJours = jours.size();
    }

    private void enregistrerApprobation() {
        exigerEnAttente("être approuvée");
        if (!verifierSolde()) {
            throw new IllegalStateException(messageSoldeInsuffisant());
        }
        if (type.isDecompteDuSolde()) {
            employe.setSoldeConge(employe.getSoldeConge() - nombreJours);
            joursDecomptes = nombreJours;
        }
        statut = StatutDemande.APPROUVEE;
    }

    private void enregistrerRefus() {
        exigerEnAttente("être refusée");
        statut = StatutDemande.REFUSEE;
    }

    private void exigerManagerAutorise(Manager manager) {
        if (manager == null) {
            throw new IllegalArgumentException("Le manager est obligatoire");
        }
        if (employe.getRole() == Role.MANAGER) {
            throw new IllegalStateException(
                    "Un manager ne valide pas sa propre demande : elle doit être validée par les RH");
        }
        if (!estManagerDeLEquipe(manager)) {
            throw new IllegalStateException("Seul le manager de l'équipe de l'employé peut traiter cette demande");
        }
    }

    private boolean estManagerDeLEquipe(Manager manager) {
        return manager != null
                && manager.getEquipe() != null
                && manager.getEquipe().getListEmp().contains(employe);
    }

    private void exigerRh(RessourceHumaine rh) {
        if (rh == null) {
            throw new IllegalArgumentException("Le membre des RH est obligatoire");
        }
    }

    private String lireJustificatif() {
        if (justificatif == null) {
            throw new IllegalStateException("Aucun justificatif n'a été fourni pour cette demande");
        }
        return justificatif.consulter();
    }

    private DemandeAbsence trouverChevauchement() {
        for (DemandeAbsence autre : employe.consulterDemandes()) {
            if (autre != this && autre.statut.estActive() && chevauche(autre)) {
                return autre;
            }
        }
        return null;
    }

    private boolean chevauche(DemandeAbsence autre) {
        return !dateDebut.isAfter(autre.dateFin) && !dateFin.isBefore(autre.dateDebut);
    }

    private LocalDate finDesAbsencesPrevues(Equipe equipe, LocalDate auPlusTot) {
        LocalDate fin = dateDebut.isAfter(auPlusTot) ? dateDebut : auPlusTot;
        for (Employe membre : equipe.getListEmp()) {
            for (DemandeAbsence autre : membre.consulterDemandes()) {
                if (autre.statut == StatutDemande.APPROUVEE && autre.dateFin.isAfter(fin)) {
                    fin = autre.dateFin;
                }
            }
        }
        for (DemandeAbsence autre : employe.consulterDemandes()) {
            if (autre != this && autre.statut.estActive() && autre.dateFin.isAfter(fin)) {
                fin = autre.dateFin;
            }
        }
        return fin;
    }

    private List<LocalDate> joursOuvresDepuis(LocalDate debut, Set<LocalDate> feries) {
        if (!estJourOuvre(debut, feries)) {
            return null;
        }
        List<LocalDate> periode = new ArrayList<>();
        LocalDate jour = debut;
        while (periode.size() < nombreJours) {
            if (estJourOuvre(jour, feries)) {
                periode.add(jour);
            }
            jour = jour.plusDays(1);
        }
        return periode;
    }

    private static boolean estJourOuvre(LocalDate jour, Set<LocalDate> feries) {
        DayOfWeek j = jour.getDayOfWeek();
        return j != DayOfWeek.SATURDAY && j != DayOfWeek.SUNDAY && !feries.contains(jour);
    }

    private boolean periodeCouverte(List<LocalDate> periode, Equipe equipe) {
        LocalDate debut = periode.get(0);
        LocalDate fin = periode.get(periode.size() - 1);
        for (DemandeAbsence autre : employe.consulterDemandes()) {
            if (autre != this && autre.statut.estActive()
                    && !debut.isAfter(autre.dateFin) && !fin.isBefore(autre.dateDebut)) {
                return false;
            }
        }
        for (LocalDate jour : periode) {
            if (!equipe.verifierEffectifMinimal(jour)) {
                return false;
            }
        }
        return true;
    }

    private String messageSoldeInsuffisant() {
        return "Solde insuffisant : " + employe.getSoldeConge() + " jour(s) disponible(s), "
                + nombreJours + " demandé(s)";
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
