package dao;

import model.Notification;
import model.TypeNotification;
import model.Utilisateur;
import java.sql.*;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

public class NotificationDAO {

    public Notification insert(Connection conn, Notification notif) throws SQLException {
        String sql = "INSERT INTO notification (destinataire_id, message, date_envoi, type, lu) VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, notif.getDestinataire().getId());
            ps.setString(2, notif.getMessage());
            ps.setTimestamp(3, new Timestamp(notif.getDateEnvoi().getTime()));
            ps.setString(4, notif.getType().name());
            ps.setBoolean(5, notif.isLu());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    notif.setId(keys.getInt(1));
                }
            }
        }
        return notif;
    }

    public List<Notification> findByDestinataire(Connection conn, int userId, Map<Integer, Utilisateur> usersById)
            throws SQLException {
        List<Notification> list = new ArrayList<>();
        String sql = "SELECT id, destinataire_id, message, date_envoi, type, lu "
                   + "FROM notification WHERE destinataire_id = ? ORDER BY date_envoi DESC, id DESC LIMIT 50";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Notification n = new Notification(
                            rs.getInt("id"),
                            rs.getString("message"),
                            new Date(rs.getTimestamp("date_envoi").getTime()),
                            TypeNotification.valueOf(rs.getString("type")),
                            usersById.get(rs.getInt("destinataire_id"))
                    );
                    n.setLu(rs.getBoolean("lu"));
                    list.add(n);
                }
            }
        }
        return list;
    }

    public void markAsRead(Connection conn, int notifId, int userId) throws SQLException {
        String sql = "UPDATE notification SET lu = TRUE WHERE id = ? AND destinataire_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, notifId);
            ps.setInt(2, userId);
            ps.executeUpdate();
        }
    }

    public void markAllAsRead(Connection conn, int userId) throws SQLException {
        String sql = "UPDATE notification SET lu = TRUE WHERE destinataire_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.executeUpdate();
        }
    }
}
