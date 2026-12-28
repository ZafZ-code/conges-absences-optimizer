package dao;

import model.Historique;
import model.Utilisateur;
import java.sql.*;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

public class HistoriqueDAO {

    public void insert(Connection conn, String action, String description, Utilisateur utilisateur) throws SQLException {
        String sql = "INSERT INTO historique (utilisateur_id, action, date_action, description) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (utilisateur != null && utilisateur.getId() > 0) {
                ps.setInt(1, utilisateur.getId());
            } else {
                ps.setNull(1, Types.INTEGER);
            }
            ps.setString(2, action);
            ps.setTimestamp(3, new Timestamp(System.currentTimeMillis()));
            ps.setString(4, description);
            ps.executeUpdate();
        }
        Historique.enregistrerAction(action, new Date(), description, utilisateur);
    }

    public List<Historique> findAll(Connection conn, Integer employeId, Map<Integer, Utilisateur> usersById)
            throws SQLException {
        List<Historique> list = new ArrayList<>();
        String sql = "SELECT id, utilisateur_id, action, date_action, description FROM historique "
                   + (employeId != null ? "WHERE utilisateur_id = ? " : "")
                   + "ORDER BY date_action DESC, id DESC LIMIT 200";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (employeId != null) {
                ps.setInt(1, employeId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int uid = rs.getInt("utilisateur_id");
                    Utilisateur u = rs.wasNull() ? null : usersById.get(uid);
                    Historique h = new Historique(
                            rs.getString("action"),
                            new Date(rs.getTimestamp("date_action").getTime()),
                            rs.getString("description"),
                            u
                    );
                    h.setId(rs.getInt("id"));
                    list.add(h);
                }
            }
        }
        return list;
    }
}
