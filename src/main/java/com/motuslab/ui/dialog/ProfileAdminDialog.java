package com.motuslab.ui.dialog;

import com.motuslab.model.User;
import com.motuslab.service.AdminService;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.view.ProfileAdminView;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;

public final class ProfileAdminDialog {

    private ProfileAdminDialog() {
    }

    public static void show(User currentUser, AdminService adminService, Runnable onLogout) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle(currentUser.isAdmin() ? "Profil ve Yönetim" : "Profilim");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.setResizable(true);
        UiHelper.styleDialog(dialog);

        Runnable logoutAndClose = () -> {
            dialog.close();
            if (onLogout != null) {
                onLogout.run();
            }
        };

        ProfileAdminView view = new ProfileAdminView(currentUser, adminService, logoutAndClose);
        dialog.setOnShown(event -> view.refresh());
        view.setPrefSize(860, currentUser.isAdmin() ? 660 : 440);

        dialog.getDialogPane().setContent(view);
        dialog.showAndWait();
    }
}
