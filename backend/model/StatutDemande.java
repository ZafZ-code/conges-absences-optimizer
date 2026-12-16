package model;

/**
 * Statut (cycle de vie) d'une demande d'absence :
 *
 *   EN_ATTENTE --approuver()--> APPROUVEE --annuler()--> ANNULEE
 *   EN_ATTENTE --refuser()----> REFUSEE
 *   EN_ATTENTE --annuler()----> ANNULEE
 *
 * REFUSEE et ANNULEE sont des statuts définitifs.
 */
public enum StatutDemande {
    EN_ATTENTE("En attente"),
    APPROUVEE("Approuvée"),
    REFUSEE("Refusée"),
    ANNULEE("Annulée");

    private final String libelle;

    StatutDemande(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }

    /**
     * Une demande active (en attente ou approuvée) réserve la période demandée :
     * elle compte dans la vérification des chevauchements et peut encore être annulée.
     */
    public boolean estActive() {
        return this == EN_ATTENTE || this == APPROUVEE;
    }
}
