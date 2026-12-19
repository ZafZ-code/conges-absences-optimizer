package model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public class RessourceHumaine extends Utilisateur {
    private ArrayList<Employe> employes = new ArrayList<>();
    private ArrayList<Equipe> equipes = new ArrayList<>();
    private ArrayList<JourFerie> joursFeries = new ArrayList<>();

    public RessourceHumaine(int id, String nom, String prenom, String email, String motDePasseHash) {
        super(id, nom, prenom, email, motDePasseHash);
    }

    public RessourceHumaine(String nom, String prenom, String email, String motDePasseHash) {
        super(nom, prenom, email, motDePasseHash);
    }

    @Override
    public Role getRole() {
        return Role.RESSOURCE_HUMAINE;
    }

    public ArrayList<Employe> getEmployes() {
        return new ArrayList<>(employes);
    }

    public ArrayList<Equipe> getEquipes() {
        return new ArrayList<>(equipes);
    }

    public ArrayList<JourFerie> getJoursFeries() {
        return new ArrayList<>(joursFeries);
    }

    /** Dates à passer au constructeur de DemandeAbsence pour compter les jours ouvrés. */
    public List<LocalDate> getDatesFeriees() {
        List<LocalDate> dates = new ArrayList<>();
        for (JourFerie jour : joursFeries) {
            dates.add(jour.getDate());
        }
        return dates;
    }

    public void ajouterEmploye(Employe employe) {
        if (employe == null) {
            throw new IllegalArgumentException("L'employé est obligatoire");
        }
        for (Employe existant : employes) {
            if (existant.getId() == employe.getId()
                    || existant.getMatricule().equalsIgnoreCase(employe.getMatricule())) {
                throw new IllegalArgumentException("Cet employé est déjà enregistré");
            }
        }
        employes.add(employe);
    }

    public void supprimerEmploye(int employeId) {
        Employe employe = null;
        for (Employe candidat : employes) {
            if (candidat.getId() == employeId) {
                employe = candidat;
                break;
            }
        }
        if (employe == null) {
            throw new IllegalArgumentException("Employé introuvable");
        }
        employes.remove(employe);
        for (Equipe equipe : equipes) {
            equipe.supprimerEmploye(employe);
        }
    }

    public void ajouterEquipe(Equipe equipe) {
        if (equipe == null) {
            throw new IllegalArgumentException("L'équipe est obligatoire");
        }
        for (Equipe existante : equipes) {
            if (existante.getId() == equipe.getId()) {
                throw new IllegalArgumentException("Cette équipe est déjà enregistrée");
            }
        }
        equipes.add(equipe);
    }

    public void modifierEquipe(Equipe equipe, String nom, int effectifMinimal) {
        if (equipe == null || !equipes.contains(equipe)) {
            throw new IllegalArgumentException("Équipe introuvable");
        }
        if (nom == null || nom.isBlank() || effectifMinimal < 0) {
            throw new IllegalArgumentException("Les informations de l'équipe sont invalides");
        }
        equipe.setNom(nom);
        equipe.setEffectifMinimal(effectifMinimal);
    }

    public void supprimerEquipe(int equipeId) {
        if (!equipes.removeIf(equipe -> equipe.getId() == equipeId)) {
            throw new IllegalArgumentException("Équipe introuvable");
        }
    }

    public void ajouterJourFerie(JourFerie jour) {
        if (jour == null || jour.getDate() == null) {
            throw new IllegalArgumentException("Le jour férié et sa date sont obligatoires");
        }
        for (JourFerie existant : joursFeries) {
            if (existant.getDate() != null && existant.getDate().equals(jour.getDate())) {
                throw new IllegalArgumentException("Ce jour férié existe déjà");
            }
        }
        joursFeries.add(jour);
    }

    public void modifierJourFerie(JourFerie jour, LocalDate date, String libelle) {
        if (jour == null || !joursFeries.contains(jour)) {
            throw new IllegalArgumentException("Jour férié introuvable");
        }
        if (date == null || libelle == null || libelle.isBlank()) {
            throw new IllegalArgumentException("La date et le libellé sont obligatoires");
        }
        jour.setDate(date);
        jour.setLibelle(libelle);
    }

    public void supprimerJourFerie(int jourId) {
        if (!joursFeries.removeIf(jour -> jour.getId() == jourId)) {
            throw new IllegalArgumentException("Jour férié introuvable");
        }
    }

    public void validerDemandeManager(DemandeAbsence demande) {
        if (demande == null || demande.getStatut() != StatutDemande.EN_ATTENTE) {
            throw new IllegalArgumentException("Seule une demande en attente peut être approuvée");
        }
        demande.approuver(this);
    }

    public void refuserDemandeManager(DemandeAbsence demande) {
        if (demande == null || demande.getStatut() != StatutDemande.EN_ATTENTE) {
            throw new IllegalArgumentException("Seule une demande en attente peut être refusée");
        }
        demande.refuser(this);
    }

    /** Compteurs RH calculés depuis les demandes actuellement chargées en mémoire. */
    public Map<String, Integer> consulterStatistiques() {
        Map<String, Integer> statistiques = new LinkedHashMap<>();
        int total = 0;
        int enAttente = 0;
        int approuvees = 0;
        int refusees = 0;
        int annulees = 0;
        for (Employe employe : employes) {
            for (DemandeAbsence demande : employe.consulterDemandes()) {
                if (demande == null) continue;
                total++;
                if (demande.getStatut() == StatutDemande.EN_ATTENTE) enAttente++;
                else if (demande.getStatut() == StatutDemande.APPROUVEE) approuvees++;
                else if (demande.getStatut() == StatutDemande.REFUSEE) refusees++;
                else if (demande.getStatut() == StatutDemande.ANNULEE) annulees++;
            }
        }
        statistiques.put("employes", employes.size());
        statistiques.put("equipes", equipes.size());
        statistiques.put("joursFeries", joursFeries.size());
        statistiques.put("demandes", total);
        statistiques.put("demandesEnAttente", enAttente);
        statistiques.put("demandesApprouvees", approuvees);
        statistiques.put("demandesRefusees", refusees);
        statistiques.put("demandesAnnulees", annulees);
        return statistiques;
    }

    /** Charge les mêmes compteurs directement depuis MySQL. */
    public Map<String, Integer> consulterStatistiques(Connection connection) throws SQLException {
        if (connection == null) {
            throw new IllegalArgumentException("La connexion à la base de données est obligatoire");
        }
        Map<String, Integer> statistiques = new LinkedHashMap<>();
        statistiques.put("employes", compter(connection, "SELECT COUNT(*) FROM employe"));
        statistiques.put("equipes", compter(connection, "SELECT COUNT(*) FROM equipe"));
        statistiques.put("joursFeries", compter(connection, "SELECT COUNT(*) FROM jour_ferie"));

        String sql = "SELECT COUNT(*) AS total, "
                   + "SUM(CASE WHEN statut = 'EN_ATTENTE' THEN 1 ELSE 0 END) AS attente, "
                   + "SUM(CASE WHEN statut = 'APPROUVEE' THEN 1 ELSE 0 END) AS approuvees, "
                   + "SUM(CASE WHEN statut = 'REFUSEE' THEN 1 ELSE 0 END) AS refusees, "
                   + "SUM(CASE WHEN statut = 'ANNULEE' THEN 1 ELSE 0 END) AS annulees "
                   + "FROM demande_absence";
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            if (result.next()) {
                statistiques.put("demandes", result.getInt("total"));
                statistiques.put("demandesEnAttente", result.getInt("attente"));
                statistiques.put("demandesApprouvees", result.getInt("approuvees"));
                statistiques.put("demandesRefusees", result.getInt("refusees"));
                statistiques.put("demandesAnnulees", result.getInt("annulees"));
            }
        }
        return statistiques;
    }

    private int compter(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            return result.next() ? result.getInt(1) : 0;
        }
    }
}
