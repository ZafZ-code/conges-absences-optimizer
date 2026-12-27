package model;

public enum TypeAbsence {
    CONGE_PAYE("Congé payé", false, true, 7),
    CONGE_SANS_SOLDE("Congé sans solde", false, false, 0),
    MALADIE("Maladie", true, false, 0),
    NAISSANCE("Naissance", true, false, 0),
    DECES("Décès", true, false, 0);

    private final String libelle;
    private final boolean declaration;
    private final boolean decompteDuSolde;
    private final int delaiPrevenanceJours;

    TypeAbsence(String libelle, boolean declaration,
                boolean decompteDuSolde, int delaiPrevenanceJours) {
        this.libelle = libelle;
        this.declaration = declaration;
        this.decompteDuSolde = decompteDuSolde;
        this.delaiPrevenanceJours = delaiPrevenanceJours;
    }

    public String getLibelle() {
        return libelle;
    }

    public boolean estDeclaration() {
        return declaration;
    }

    public boolean isJustificatifObligatoire() {
        return declaration;
    }

    public boolean isDeclarableApresCoup() {
        return declaration;
    }

    public boolean isMotifConfidentiel() {
        return declaration;
    }

    public boolean isDecompteDuSolde() {
        return decompteDuSolde;
    }

    public int getDelaiPrevenanceJours() {
        return delaiPrevenanceJours;
    }
}
