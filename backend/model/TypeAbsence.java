package model;

/**
 * Types d'absence qu'un employé peut demander.
 *
 * Chaque type porte ses règles de gestion, utilisées par DemandeAbsence :
 *  - justificatifObligatoire : une pièce doit être fournie
 *                              (certificat médical, acte de naissance, acte de décès) ;
 *  - decompteDuSolde         : les jours sont retirés du solde de congés de l'employé ;
 *  - delaiPrevenanceJours    : nombre minimal de jours entre le dépôt de la demande
 *                              et le début de l'absence (0 = aucun délai exigé).
 */
public enum TypeAbsence {

    //                 libellé             justificatif   décompté du solde   délai (jours)
    CONGE_PAYE        ("Congé payé",       false,         true,               7),
    CONGE_SANS_SOLDE  ("Congé sans solde", false,         false,              0),
    MALADIE           ("Maladie",          true,          false,              0),
    NAISSANCE         ("Naissance",        true,          false,              0),
    DECES             ("Décès",            true,          false,              0);

    private final String libelle;
    private final boolean justificatifObligatoire;
    private final boolean decompteDuSolde;
    private final int delaiPrevenanceJours;

    TypeAbsence(String libelle, boolean justificatifObligatoire,
                boolean decompteDuSolde, int delaiPrevenanceJours) {
        this.libelle = libelle;
        this.justificatifObligatoire = justificatifObligatoire;
        this.decompteDuSolde = decompteDuSolde;
        this.delaiPrevenanceJours = delaiPrevenanceJours;
    }

    public String getLibelle() {
        return libelle;
    }

    public boolean isJustificatifObligatoire() {
        return justificatifObligatoire;
    }

    public boolean isDecompteDuSolde() {
        return decompteDuSolde;
    }

    public int getDelaiPrevenanceJours() {
        return delaiPrevenanceJours;
    }
}
