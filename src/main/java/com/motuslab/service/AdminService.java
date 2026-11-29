package com.motuslab.service;

import com.motuslab.dao.UserDao;
import com.motuslab.exception.AuthorizationException;
import com.motuslab.exception.NotFoundException;
import com.motuslab.exception.ValidationException;
import com.motuslab.model.SimulationTypeStat;
import com.motuslab.model.User;
import org.mindrot.jbcrypt.BCrypt;

import java.util.List;

public class AdminService {

    private final UserDao userDao;

    public AdminService() {
        this(new UserDao());
    }

    public AdminService(UserDao userDao) {
        this.userDao = userDao;
    }

    public List<User> getAllUsers() {
        requireAdmin();
        return userDao.findAll();
    }

    public List<String> getAllRoleNames() {
        requireAdmin();
        return userDao.findAllRoleNames();
    }

    public List<SimulationTypeStat> getSimulationTypeStats() {
        requireAdmin();
        return userDao.findSimulationTypeStats();
    }

    public void setUserActive(int targetUserId, boolean active) {
        User currentAdmin = requireAdmin();

        if (currentAdmin.getId() == targetUserId && !active) {
            throw new ValidationException("Kendi hesabınızı pasif duruma alamazsınız.");
        }

        userDao.findById(targetUserId)
                .orElseThrow(() -> new NotFoundException("Kullanıcı bulunamadı."));

        userDao.updateActiveStatus(targetUserId, active);
    }

    public void changeUserRole(int targetUserId, String newRoleName) {
        User currentAdmin = requireAdmin();

        if (newRoleName == null || newRoleName.isBlank()) {
            throw new ValidationException("Geçerli bir rol seçin.");
        }

        String cleanRole = newRoleName.trim();
        if (currentAdmin.getId() == targetUserId && !"ADMIN".equalsIgnoreCase(cleanRole)) {
            throw new ValidationException("Kendi ADMIN rolünüzü düşüremezsiniz.");
        }

        userDao.findById(targetUserId)
                .orElseThrow(() -> new NotFoundException("Kullanıcı bulunamadı."));

        List<String> validRoles = userDao.findAllRoleNames();
        if (!validRoles.contains(cleanRole)) {
            throw new ValidationException("Geçersiz rol: " + cleanRole);
        }

        userDao.updateRoleByName(targetUserId, cleanRole);
    }

    public void updateOwnProfile(String fullName, String email) {
        User currentUser = SessionManager.requireCurrentUser();
        String cleanName = AuthService.validateFullName(fullName);
        String cleanEmail = AuthService.validateEmail(email);
        if (cleanEmail.equalsIgnoreCase(currentUser.getEmail())) {
            cleanEmail = currentUser.getEmail();
        } else if (userDao.existsByEmail(cleanEmail)) {
            throw new ValidationException("Bu e-posta adresi zaten kayıtlı.");
        }
        userDao.updateProfile(currentUser.getId(), cleanName, cleanEmail);
        currentUser.setFullName(cleanName);
        currentUser.setEmail(cleanEmail);
    }

    public void changeOwnPassword(String currentPassword, String newPassword, String confirmPassword) {
        User currentUser = SessionManager.requireCurrentUser();

        if (currentPassword == null || currentPassword.isBlank()) {
            throw new ValidationException("Mevcut şifrenizi girin.");
        }
        if (newPassword == null || newPassword.length() < 6) {
            throw new ValidationException("Yeni şifre en az 6 karakter olmalıdır.");
        }
        if (!newPassword.equals(confirmPassword)) {
            throw new ValidationException("Yeni şifreler eşleşmiyor.");
        }

        User dbUser = userDao.findById(currentUser.getId())
                .orElseThrow(() -> new NotFoundException("Kullanıcı bulunamadı."));

        if (!BCrypt.checkpw(currentPassword, dbUser.getPasswordHash())) {
            throw new ValidationException("Mevcut şifre hatalı.");
        }

        String newHash = BCrypt.hashpw(newPassword, BCrypt.gensalt(12));
        userDao.updatePasswordHash(currentUser.getId(), newHash);
        currentUser.setPasswordHash(newHash);
    }

    private User requireAdmin() {
        User currentUser = SessionManager.requireCurrentUser();
        if (!currentUser.isAdmin()) {
            throw new AuthorizationException("Bu işlem için ADMIN yetkisi gereklidir.");
        }
        return currentUser;
    }
}
