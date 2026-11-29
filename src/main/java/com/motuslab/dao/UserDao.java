package com.motuslab.dao;

import com.motuslab.config.DatabaseConnection;
import com.motuslab.exception.DataAccessException;
import com.motuslab.exception.NotFoundException;
import com.motuslab.exception.ValidationException;
import com.motuslab.model.SimulationTypeStat;
import com.motuslab.model.User;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class UserDao {

    private static final String BASE_SELECT = """
            SELECT u.id, u.role_id, r.name AS role_name, u.username, u.email,
                   u.password_hash, u.full_name, u.is_active,
                   u.last_login_at, u.created_at, u.updated_at
            FROM users u
            JOIN roles r ON r.id = u.role_id
            """;

    public Optional<User> findByUsernameOrEmail(String identifier) {
        String sql = BASE_SELECT + " WHERE LOWER(u.username) = LOWER(?) OR LOWER(u.email) = LOWER(?)";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, identifier);
            ps.setString(2, identifier);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Kullanıcı sorgulanırken hata oluştu.", e);
        }
    }

    public Optional<User> findByUsername(String username) {
        String sql = BASE_SELECT + " WHERE LOWER(u.username) = LOWER(?)";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, username);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Kullanıcı adı ile sorgulanırken hata oluştu.", e);
        }
    }

    public Optional<User> findById(int id) {
        String sql = BASE_SELECT + " WHERE u.id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, id);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Kullanıcı ID ile sorgulanırken hata oluştu.", e);
        }
    }

    public boolean existsByUsername(String username) {
        String sql = "SELECT 1 FROM users WHERE LOWER(username) = LOWER(?)";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Kullanıcı adı kontrolü sırasında hata oluştu.", e);
        }
    }

    public boolean existsByEmail(String email) {
        String sql = "SELECT 1 FROM users WHERE LOWER(email) = LOWER(?)";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new DataAccessException("E-posta kontrolü sırasında hata oluştu.", e);
        }
    }

    public boolean existsAnyAdmin() {
        String sql = """
                SELECT 1
                FROM users u
                JOIN roles r ON r.id = u.role_id
                WHERE r.name = 'ADMIN'
                LIMIT 1
                """;

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            return rs.next();
        } catch (SQLException e) {
            throw new DataAccessException("Admin hesabı kontrol edilirken hata oluştu.", e);
        }
    }

    public Optional<Integer> findRoleIdByName(String roleName) {
        String sql = "SELECT id FROM roles WHERE name = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, roleName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getInt("id")) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Rol bilgisi alınırken hata oluştu.", e);
        }
    }

    public User create(User user) {
        String sql = """
                INSERT INTO users (role_id, username, email, password_hash, full_name, is_active)
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING id, created_at, updated_at
                """;

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, user.getRoleId());
            ps.setString(2, user.getUsername());
            ps.setString(3, user.getEmail());
            ps.setString(4, user.getPasswordHash());
            ps.setString(5, user.getFullName());
            ps.setBoolean(6, user.isActive());

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    user.setId(rs.getInt("id"));
                    user.setCreatedAt(rs.getObject("created_at", OffsetDateTime.class));
                    user.setUpdatedAt(rs.getObject("updated_at", OffsetDateTime.class));
                    return user;
                }
                throw new DataAccessException("Kullanıcı oluşturuldu ancak ID döndürülemedi.");
            }
        } catch (SQLException e) {
            throw new DataAccessException("Kullanıcı kaydedilirken hata oluştu.", e);
        }
    }

    public void updateLastLogin(int userId) {
        String sql = "UPDATE users SET last_login_at = CURRENT_TIMESTAMP WHERE id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Son giriş zamanı güncellenirken hata oluştu.", e);
        }
    }

    public void updateProfile(int userId, String fullName, String email) {
        String sql = "UPDATE users SET full_name = ?, email = ? WHERE id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, fullName);
            ps.setString(2, email);
            ps.setInt(3, userId);
            if (ps.executeUpdate() == 0) {
                throw new NotFoundException("Kullanıcı bulunamadı.");
            }
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) {
                throw new ValidationException("Bu e-posta adresi zaten kayıtlı.");
            }
            throw new DataAccessException("Profil güncellenirken hata oluştu.", e);
        }
    }

    public void updatePasswordHash(int userId, String passwordHash) {
        String sql = "UPDATE users SET password_hash = ? WHERE id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, passwordHash);
            ps.setInt(2, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Şifre güncellenirken hata oluştu.", e);
        }
    }

    public List<User> findAll() {
        String sql = BASE_SELECT + " ORDER BY u.id ASC";
        List<User> users = new ArrayList<>();

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                users.add(mapRow(rs));
            }
            return users;
        } catch (SQLException e) {
            throw new DataAccessException("Kullanıcı listesi alınırken hata oluştu.", e);
        }
    }

    public List<String> findAllRoleNames() {
        String sql = "SELECT name FROM roles ORDER BY id ASC";
        List<String> roles = new ArrayList<>();

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                roles.add(rs.getString("name"));
            }
            return roles;
        } catch (SQLException e) {
            throw new DataAccessException("Roller alınırken hata oluştu.", e);
        }
    }

    public void updateActiveStatus(int userId, boolean active) {
        String sql = "UPDATE users SET is_active = ? WHERE id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setBoolean(1, active);
            ps.setInt(2, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Kullanıcı durumu güncellenirken hata oluştu.", e);
        }
    }

    public void updateRoleByName(int userId, String roleName) {
        String sql = """
                UPDATE users
                SET role_id = (SELECT id FROM roles WHERE name = ?)
                WHERE id = ?
                """;

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, roleName);
            ps.setInt(2, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Kullanıcı rolü güncellenirken hata oluştu.", e);
        }
    }

    public List<SimulationTypeStat> findSimulationTypeStats() {
        String sql = """
                SELECT st.code AS sim_code, st.name AS sim_name,
                       COUNT(DISTINCT e.id)::int AS experiment_count,
                       COUNT(sr.id)::int AS total_runs,
                       COUNT(sr.id) FILTER (WHERE sr.status = 'COMPLETED')::int AS completed_runs,
                       COUNT(sr.id) FILTER (WHERE sr.status = 'FAILED')::int AS failed_runs
                FROM simulation_types st
                LEFT JOIN experiments e ON e.simulation_type_id = st.id
                LEFT JOIN simulation_runs sr ON sr.experiment_id = e.id
                GROUP BY st.id, st.code, st.name
                ORDER BY st.id ASC
                """;
        List<SimulationTypeStat> stats = new ArrayList<>();

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                stats.add(new SimulationTypeStat(
                        rs.getString("sim_code"),
                        rs.getString("sim_name"),
                        rs.getInt("experiment_count"),
                        rs.getInt("total_runs"),
                        rs.getInt("completed_runs"),
                        rs.getInt("failed_runs")
                ));
            }
            return stats;
        } catch (SQLException e) {
            throw new DataAccessException("Sistem istatistikleri alınırken hata oluştu.", e);
        }
    }

    private User mapRow(ResultSet rs) throws SQLException {
        User user = new User();
        user.setId(rs.getInt("id"));
        user.setRoleId(rs.getInt("role_id"));
        user.setRoleName(rs.getString("role_name"));
        user.setUsername(rs.getString("username"));
        user.setEmail(rs.getString("email"));
        user.setPasswordHash(rs.getString("password_hash"));
        user.setFullName(rs.getString("full_name"));
        user.setActive(rs.getBoolean("is_active"));
        user.setLastLoginAt(rs.getObject("last_login_at", OffsetDateTime.class));
        user.setCreatedAt(rs.getObject("created_at", OffsetDateTime.class));
        user.setUpdatedAt(rs.getObject("updated_at", OffsetDateTime.class));
        return user;
    }
}
