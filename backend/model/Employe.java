package model;
import java.time.LocalDate;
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
        verifierNouvelleDemande(demande);
        if (justif != null) {
            demande.ajouterJustificatif(justif.getId(), justif.getReference());
        }
        if (demande.getType().isDecompteDuSolde() && demande.getNombreJours() == 0) {
            throw new IllegalArgumentException("La demande ne contient aucun jour ouvré");
        }
        List<String> conflits = demande.detecterConflits();
        if (!conflits.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ; ", conflits));
        }
        demandes.add(demande);
    }

    // Saisie d'un congé déjà pris (ex. août 2026), utile pour calculer la rotation :
    // pas de contrôle de délai et le solde actuel ne change pas
    public void enregistrerAbsencePassee(DemandeAbsence demande) {
        verifierNouvelleDemande(demande);
        if (!demande.getDateFin().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Seule une absence terminée peut être saisie dans l'historique");
        }
        demande.setStatut(StatutDemande.APPROUVEE);
        demandes.add(demande);
    }

    /** Charge une demande déjà persistée en base sans re-valider les règles de saisie. */
    public void chargerDemandeExistante(DemandeAbsence demande) {
        verifierNouvelleDemande(demande);
        demandes.add(demande);
    }

    private void verifierNouvelleDemande(DemandeAbsence demande) {
        if (demande == null) {
            throw new IllegalArgumentException("La demande est obligatoire");
        }
        if (demande.getEmploye() != this) {
            throw new IllegalArgumentException("Cette demande appartient à un autre employé");
        }
        if (demandes.contains(demande)) {
            throw new IllegalArgumentException("Cette demande est déjà déposée");
        }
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
