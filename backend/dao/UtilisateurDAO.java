package dao;

import model.*;
import util.PasswordUtils;

import java.sql.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class UtilisateurDAO {

    public Utilisateur authenticate(Connection conn, String email, String plainPassword) throws SQLException {
        if (email == null || email.isBlank() || plainPassword == null || plainPassword.isBlank()) {
            return null;
        }
        String sql = "SELECT u.id, u.nom, u.prenom, u.email, u.mot_de_passe_hash, u.role, "
                   + "e.matricule, e.anciennete, e.solde_conge, e.equipe_id "
                   + "FROM utilisateur u LEFT JOIN employe e ON u.id = e.utilisateur_id "
                   + "WHERE LOWER(u.email) = LOWER(?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                String storedHash = rs.getString("mot_de_passe_hash");
                if (!PasswordUtils.verifyPassword(plainPassword, storedHash)) {
                    return null;
                }
                Map<Integer, Equipe> equipes = new LinkedHashMap<>();
                for (Equipe eq : new EquipeDAO().findAll(conn)) {
                    equipes.put(eq.getId(), eq);
                }
                return mapRow(rs, equipes);
            }
        }
    }

    public Map<Integer, Utilisateur> findAllMap(Connection conn, Map<Integer, Equipe> equipesById) throws SQLException {
        Map<Integer, Utilisateur> map = new LinkedHashMap<>();
        String sql = "SELECT u.id, u.nom, u.prenom, u.email, u.mot_de_passe_hash, u.role, "
                   + "e.matricule, e.anciennete, e.solde_conge, e.equipe_id "
                   + "FROM utilisateur u LEFT JOIN employe e ON u.id = e.utilisateur_id "
                   + "ORDER BY u.id";
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Utilisateur u = mapRow(rs, equipesById);
                map.put(u.getId(), u);
            }
        }
        return map;
    }

    public Utilisateur insert(Connection conn, Utilisateur user, Integer equipeId) throws SQLException {
        boolean oldAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            user.creerCompte(conn);
            if (user instanceof Employe emp) {
                String sql = "INSERT INTO employe (utilisateur_id, matricule, anciennete, solde_conge, equipe_id) "
                           + "VALUES (?, ?, ?, ?, ?)";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setInt(1, emp.getId());
                    ps.setString(2, emp.getMatricule());
                    ps.setInt(3, emp.getAnciennete());
                    ps.setInt(4, emp.getSoldeConge());
                    if (equipeId != null && equipeId > 0) {
                        ps.setInt(5, equipeId);
                    } else {
                        ps.setNull(5, Types.INTEGER);
                    }
                    ps.executeUpdate();
                }
            }
            conn.commit();
            return user;
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(oldAutoCommit);
        }
    }

    public void updateEmploye(Connection conn, int id, String nom, String prenom, String email,
                              String matricule, int anciennete, int soldeConge, Role role, Integer equipeId)
            throws SQLException {
        boolean oldAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            String sqlU = "UPDATE utilisateur SET nom = ?, prenom = ?, email = ?, role = ? WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(sqlU)) {
                ps.setString(1, nom);
                ps.setString(2, prenom);
                ps.setString(3, email);
                ps.setString(4, role.name());
                ps.setInt(5, id);
                if (ps.executeUpdate() != 1) {
                    throw new IllegalArgumentException("Utilisateur introuvable");
                }
            }
            if (role == Role.EMPLOYE || role == Role.MANAGER) {
                String sqlE = "UPDATE employe SET matricule = ?, anciennete = ?, solde_conge = ?, equipe_id = ? "
                            + "WHERE utilisateur_id = ?";
                try (PreparedStatement ps = conn.prepareStatement(sqlE)) {
                    ps.setString(1, matricule);
                    ps.setInt(2, anciennete);
                    ps.setInt(3, soldeConge);
                    if (equipeId != null && equipeId > 0) {
                        ps.setInt(4, equipeId);
                    } else {
                        ps.setNull(4, Types.INTEGER);
                    }
                    ps.setInt(5, id);
                    ps.executeUpdate();
                }
            }
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(oldAutoCommit);
        }
    }

    public void updateSolde(Connection conn, int employeId, int nouveauSolde) throws SQLException {
        String sql = "UPDATE employe SET solde_conge = ? WHERE utilisateur_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, nouveauSolde);
            ps.setInt(2, employeId);
            ps.executeUpdate();
        }
    }

    public void delete(Connection conn, int id) throws SQLException {
        String sql = "DELETE FROM utilisateur WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            if (ps.executeUpdate() != 1) {
                throw new IllegalArgumentException("Utilisateur introuvable");
            }
        }
    }

    public List<Manager> findManagersByEquipe(Connection conn, int equipeId, Map<Integer, Utilisateur> usersById) {
        List<Manager> managers = new ArrayList<>();
        for (Utilisateur u : usersById.values()) {
            if (u instanceof Manager m && m.getEquipe() != null && m.getEquipe().getId() == equipeId) {
                managers.add(m);
            }
        }
        return managers;
    }

    private Utilisateur mapRow(ResultSet rs, Map<Integer, Equipe> equipesById) throws SQLException {
        int id = rs.getInt("id");
        String nom = rs.getString("nom");
        String prenom = rs.getString("prenom");
        String email = rs.getString("email");
        String hash = rs.getString("mot_de_passe_hash");
        Role role = Role.valueOf(rs.getString("role"));

        if (role == Role.RESSOURCE_HUMAINE) {
            return new RessourceHumaine(id, nom, prenom, email, hash);
        }
        String matricule = rs.getString("matricule");
        int anciennete = rs.getInt("anciennete");
        int solde = rs.getInt("solde_conge");
        int eqId = rs.getInt("equipe_id");
        Equipe eq = rs.wasNull() ? null : equipesById.get(eqId);

        if (role == Role.MANAGER) {
            Manager m = new Manager(id, nom, prenom, email, hash, matricule, anciennete, solde, eq);
            if (eq != null) {
                eq.ajouterEmploye(m);
            }
            return m;
        }
        Employe emp = new Employe(id, nom, prenom, email, hash, matricule, anciennete, solde);
        if (eq != null) {
            eq.ajouterEmploye(emp);
        }
        return emp;
    }
}
