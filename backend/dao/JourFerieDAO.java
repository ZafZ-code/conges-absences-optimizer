package dao;

import model.JourFerie;
import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class JourFerieDAO {

    public JourFerie insert(Connection conn, JourFerie jf) throws SQLException {
        String sql = "INSERT INTO jour_ferie (date, libelle) VALUES (?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setDate(1, Date.valueOf(jf.getDate()));
            ps.setString(2, jf.getLibelle());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    jf.setId(keys.getInt(1));
                }
            }
        }
        return jf;
    }

    public void update(Connection conn, JourFerie jf) throws SQLException {
        jf.modifier(conn);
    }

    public void delete(Connection conn, int id) throws SQLException {
        String sql = "DELETE FROM jour_ferie WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            if (ps.executeUpdate() != 1) {
                throw new IllegalArgumentException("Jour férié introuvable");
            }
        }
    }

    public List<JourFerie> findAll(Connection conn) throws SQLException {
        List<JourFerie> list = new ArrayList<>();
        String sql = "SELECT id, date, libelle FROM jour_ferie ORDER BY date";
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new JourFerie(rs.getInt("id"), rs.getDate("date").toLocalDate(), rs.getString("libelle")));
            }
        }
        return list;
    }

    public List<LocalDate> findAllDates(Connection conn) throws SQLException {
        List<LocalDate> dates = new ArrayList<>();
        for (JourFerie jf : findAll(conn)) {
            dates.add(jf.getDate());
        }
        return dates;
    }
}
