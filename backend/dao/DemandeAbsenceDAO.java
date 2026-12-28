package dao;

import model.DemandeAbsence;
import model.Employe;
import model.Justificatif;
import model.StatutDemande;
import model.TypeAbsence;
import model.Utilisateur;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public class DemandeAbsenceDAO {

    public DemandeAbsence insert(Connection conn, DemandeAbsence demande) throws SQLException {
        boolean ancienAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            if (demande.getJustificatif() != null) {
                insererJustificatif(conn, demande.getJustificatif());
            }
            insererDemande(conn, demande);
            conn.commit();
            return demande;
        } catch (SQLException | RuntimeException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(ancienAutoCommit);
        }
    }

    public List<DemandeAbsence> loadAll(Connection conn, Map<Integer, Utilisateur> utilisateurs,
                                        Collection<LocalDate> joursFeries) throws SQLException {
        List<DemandeAbsence> demandes = new ArrayList<>();
        String sql = "SELECT d.id, d.employe_id, d.type, d.date_debut, d.date_fin, d.statut, d.jours_decomptes, "
                   + "d.date_creation, d.score_priorite, d.justificatif_id, j.reference, j.date_fourniture "
                   + "FROM demande_absence d LEFT JOIN justificatif j ON d.justificatif_id = j.id "
                   + "ORDER BY d.id";
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                if (utilisateurs.get(rs.getInt("employe_id")) instanceof Employe employe) {
                    DemandeAbsence demande = lireDemande(rs, employe, joursFeries);
                    employe.chargerDemandeExistante(demande);
                    demandes.add(demande);
                }
            }
        }
        for (DemandeAbsence demande : demandes) {
            if (demande.getStatut() == StatutDemande.EN_ATTENTE) {
                demande.calculerScore();
            }
        }
        return demandes;
    }

    public void updateStatutAndSolde(Connection conn, DemandeAbsence demande) throws SQLException {
        boolean ancienAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            String sql = "UPDATE demande_absence SET statut = ?, nombre_jours = ?, jours_decomptes = ?, "
                       + "score_priorite = ? WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, demande.getStatut().name());
                ps.setInt(2, demande.getNombreJours());
                ps.setInt(3, demande.getJoursDecomptes());
                ps.setDouble(4, demande.getScorePriorite());
                ps.setInt(5, demande.getId());
                if (ps.executeUpdate() != 1) {
                    throw new IllegalArgumentException("Demande introuvable");
                }
            }
            Employe employe = demande.getEmploye();
            new UtilisateurDAO().updateSolde(conn, employe.getId(), employe.getSoldeConge());
            conn.commit();
        } catch (SQLException | RuntimeException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(ancienAutoCommit);
        }
    }

    private void insererDemande(Connection conn, DemandeAbsence demande) throws SQLException {
        String sql = "INSERT INTO demande_absence (employe_id, type, date_debut, date_fin, statut, nombre_jours, "
                   + "jours_decomptes, date_creation, score_priorite, justificatif_id) "
                   + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, demande.getEmploye().getId());
            ps.setString(2, demande.getType().name());
            ps.setObject(3, demande.getDateDebut());
            ps.setObject(4, demande.getDateFin());
            ps.setString(5, demande.getStatut().name());
            ps.setInt(6, demande.getNombreJours());
            ps.setInt(7, demande.getJoursDecomptes());
            ps.setObject(8, demande.getDateCreation());
            ps.setDouble(9, demande.getScorePriorite());
            if (demande.getJustificatif() != null) {
                ps.setInt(10, demande.getJustificatif().getId());
            } else {
                ps.setNull(10, Types.INTEGER);
            }
            ps.executeUpdate();
            demande.setId(lireIdGenere(ps));
        }
    }

    private void insererJustificatif(Connection conn, Justificatif justificatif) throws SQLException {
        String sql = "INSERT INTO justificatif (reference, date_fourniture) VALUES (?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, justificatif.getReference());
            ps.setObject(2, justificatif.getDateFourniture());
            ps.executeUpdate();
            justificatif.setId(lireIdGenere(ps));
        }
    }

    private int lireIdGenere(PreparedStatement ps) throws SQLException {
        try (ResultSet cles = ps.getGeneratedKeys()) {
            if (!cles.next()) {
                throw new SQLException("La base n'a pas retourné d'identifiant");
            }
            return cles.getInt(1);
        }
    }

    private DemandeAbsence lireDemande(ResultSet rs, Employe employe, Collection<LocalDate> joursFeries)
            throws SQLException {
        DemandeAbsence demande = new DemandeAbsence(
                rs.getInt("id"),
                employe,
                TypeAbsence.valueOf(rs.getString("type")),
                rs.getObject("date_debut", LocalDate.class),
                rs.getObject("date_fin", LocalDate.class),
                joursFeries);
        demande.setStatut(StatutDemande.valueOf(rs.getString("statut")));
        demande.setJoursDecomptes(rs.getInt("jours_decomptes"));
        demande.setDateCreation(rs.getObject("date_creation", LocalDate.class));
        demande.setScorePriorite(rs.getDouble("score_priorite"));
        int justificatifId = rs.getInt("justificatif_id");
        if (!rs.wasNull()) {
            demande.setJustificatif(new Justificatif(justificatifId, rs.getString("reference"),
                    rs.getObject("date_fourniture", LocalDate.class)));
        }
        return demande;
    }
}
