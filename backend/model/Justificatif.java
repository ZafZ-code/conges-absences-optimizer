package model;

import java.time.LocalDate;

/**
 * Pièce justificative d'une demande d'absence
 * (certificat médical, acte de naissance, acte de décès...).
 *
 * Composition avec DemandeAbsence : le justificatif est créé par la demande
 * (DemandeAbsence.ajouterJustificatif) et n'existe pas en dehors d'elle.
 */
public class Justificatif {

    private int id;
    private String reference;
    private LocalDate dateFourniture;

    public Justificatif(int id, String reference, LocalDate dateFourniture) {
        if (dateFourniture == null) {
            throw new IllegalArgumentException("La date de fourniture est obligatoire");
        }
        if (dateFourniture.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("La date de fourniture ne peut pas être dans le futur");
        }
        this.id = id;
        this.reference = validerReference(reference);
        this.dateFourniture = dateFourniture;
    }

    /** Justificatif fourni aujourd'hui. */
    public Justificatif(int id, String reference) {
        this(id, reference, LocalDate.now());
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getReference() {
        return reference;
    }

    public LocalDate getDateFourniture() {
        return dateFourniture;
    }

    /** Retourne les informations du justificatif sous forme lisible. */
    public String consulter() {
        return "Justificatif n°" + id + " - référence : " + reference + " - fourni le " + dateFourniture;
    }

    /** Remplace la référence du justificatif (par exemple après l'envoi d'un document corrigé). */
    public void modifierReference(String nouvelleReference) {
        this.reference = validerReference(nouvelleReference);
    }

    @Override
    public String toString() {
        return consulter();
    }

    private static String validerReference(String reference) {
        if (reference == null || reference.isBlank()) {
            throw new IllegalArgumentException("La référence du justificatif est obligatoire");
        }
        return reference.trim();
    }
}
