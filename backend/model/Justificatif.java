package model;

import java.time.LocalDate;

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

    public String consulter() {
        return "Justificatif n°" + id + " - référence : " + reference + " - fourni le " + dateFourniture;
    }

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
