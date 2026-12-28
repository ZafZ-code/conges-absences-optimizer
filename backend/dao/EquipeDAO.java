package dao;

import model.Equipe;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class EquipeDAO {

    public Equipe insert(Connection conn, Equipe equipe) throws SQLException {
        String sql = "INSERT INTO equipe (nom, effectif_minimal) VALUES (?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, equipe.getNom());
            ps.setInt(2, equipe.getEffectifMinimal());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    equipe.setId(keys.getInt(1));
                }
            }
        }
        return equipe;
    }

    public void update(Connection conn, Equipe equipe) throws SQLException {
        String sql = "UPDATE equipe SET nom = ?, effectif_minimal = ? WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, equipe.getNom());
            ps.setInt(2, equipe.getEffectifMinimal());
            ps.setInt(3, equipe.getId());
            if (ps.executeUpdate() != 1) {
                throw new IllegalArgumentException("Équipe introuvable");
            }
        }
    }

    public void delete(Connection conn, int id) throws SQLException {
        String sql = "DELETE FROM equipe WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            if (ps.executeUpdate() != 1) {
                throw new IllegalArgumentException("Équipe introuvable");
            }
        }
    }

    public List<Equipe> findAll(Connection conn) throws SQLException {
        List<Equipe> list = new ArrayList<>();
        String sql = "SELECT id, nom, effectif_minimal FROM equipe ORDER BY id";
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Equipe(rs.getInt("id"), rs.getString("nom"), rs.getInt("effectif_minimal")));
            }
        }
        return list;
    }

    public Equipe findById(Connection conn, int id) throws SQLException {
        String sql = "SELECT id, nom, effectif_minimal FROM equipe WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new Equipe(rs.getInt("id"), rs.getString("nom"), rs.getInt("effectif_minimal"));
                }
                return null;
            }
        }
    }
}
