package model;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

public class Employe extends Utilisateur {
    private String matricule;
    private int anciennete;
    private int soldeConge;
    private ArrayList<DemandeAbsence> demandes = new ArrayList<>();
    // Constructeur pour l'employe avec id 
    public Employe(int id, String nom, String prenom, String email, String motDePasseHash,
         String matricule, int anciennete, int soldeConge ){
        super(id, nom, prenom, email, motDePasseHash);
        setMatricule(matricule);
        setAnciennete(anciennete);
        setSoldeConge(soldeConge);
    }

    public Employe(String nom, String prenom, String email, String motDePasseHash,
         String matricule, int anciennete, int soldeConge ){
        super(nom, prenom, email, motDePasseHash);
        setMatricule(matricule);
        setAnciennete(anciennete);
        setSoldeConge(soldeConge);
    }
    // Définir la méthode abstraite dans Untilisateur
    public Role getRole(){
        return Role.EMPLOYE;
    }

    //Les Getters et Setters
    
    // Les Getters 
    public String getMatricule(){
        return matricule;
    }
    public int getAnciennte(){
        return anciennete;
    }
    public int getAnciennete(){
        return anciennete;
    }
    public int getSoldeConge(){
        return soldeConge;
    }
    public int consulterSolde(){
        return soldeConge;
    }
    public ArrayList<DemandeAbsence> consulterDemandes(){
        // Retourner une copie de la Liste demande pour ne pas faire
        // des modification sur la liste original
        return new ArrayList<>(demandes);
    }


    // Les Setters
    public final void setMatricule(String matricule){
        if(matricule==null || matricule.isBlank()){
            throw new IllegalArgumentException("Matricule invalide");
        }
        this.matricule = matricule;
    }

    public final void setAnciennete(int anciennete){
        if(anciennete<0){
            throw new IllegalArgumentException("Anciennete invalide valeur entrée est negative");
        }
        this.anciennete = anciennete;
    }

    public final void setSoldeConge(int soldeConge){
        if(soldeConge<0){
            throw new IllegalArgumentException("Solde de Congé invalide valuer entrée est negative");
        }
        this.soldeConge = soldeConge;
    }

    public void deposerDemande(DemandeAbsence demande, Justificatif justif) {
        if (demande == null) {
            throw new IllegalArgumentException("La demande est obligatoire");
        }
        LocalDate debut = demande.getDateDebut();
        LocalDate fin = demande.getDateFin();
        if (debut == null || fin == null || fin.isBefore(debut)) {
            throw new IllegalArgumentException("Dates invalides");
        }
        TypeAbsence type = demande.getType();
        if (type == null) {
            throw new IllegalArgumentException("Le type d'absence est obligatoire");
        }
        boolean exigeJustificatif = type == TypeAbsence.MALADIE
                || type == TypeAbsence.NAISSANCE || type == TypeAbsence.DECES;
        if (exigeJustificatif && (justif == null || justif.getReference() == null
                || justif.getReference().isBlank())) {
            throw new IllegalArgumentException("Justificatif manquant");
        }
        if (!verifierDelai(demande)) {
            throw new IllegalArgumentException("Délai de prévenance de 7 jours non respecté");
        }
        for (DemandeAbsence d : demandes) {
            if (d == null || d.getDateDebut() == null || d.getDateFin() == null) {
                continue;
            }
            boolean active = d.getStatut() == StatutDemande.EN_ATTENTE
                          || d.getStatut() == StatutDemande.APPROUVEE;
            boolean chevauche = !fin.isBefore(d.getDateDebut()) && !debut.isAfter(d.getDateFin());
            if (active && chevauche) {
                throw new IllegalArgumentException("Chevauchement avec une autre demande");
            }
        }
        if (type == TypeAbsence.CONGE_PAYE && !verifierSolde(demande)) {
            throw new IllegalArgumentException(
                "Solde insuffisant : " + soldeConge + " disponible(s), " + demande.getNombreJours() + " demandé(s)");
        }
        demandes.add(demande);
    }

    private boolean verifierDelai(DemandeAbsence demande) {
        return demande.getType() != TypeAbsence.CONGE_PAYE
                || ChronoUnit.DAYS.between(LocalDate.now(), demande.getDateDebut()) >= 7;
    }

    private boolean verifierSolde(DemandeAbsence demande) {
        return demande.getNombreJours() > 0 && demande.getNombreJours() <= soldeConge;
    }

    public void annulerDemande(int idDemande){
        for (DemandeAbsence d : demandes) {
            if (d != null && d.getId() == idDemande) {
                d.annuler();
                return;
            }
        }
        throw new IllegalArgumentException("Demande introuvable");
    }

}
