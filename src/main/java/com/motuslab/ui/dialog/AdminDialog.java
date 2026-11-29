package com.motuslab.ui.dialog;

import com.motuslab.model.User;
import com.motuslab.service.AdminService;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.view.AdminView;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.stage.Window;

import static com.motuslab.ui.I18n.bind;

public final class AdminDialog {

    private AdminDialog() {
    }

    public static void show(Window owner, User currentUser, AdminService adminService) {
        if (!currentUser.isAdmin()) {
            return;
        }

        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner);
        bind(dialog.titleProperty(), "ui.administration");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.setResizable(true);
        UiHelper.styleDialog(dialog);

        AdminView view = new AdminView(currentUser, adminService);
        view.setPrefSize(840, 460);
        dialog.getDialogPane().setContent(view);
        dialog.setOnShown(event -> view.loadUsers());
        dialog.showAndWait();
    }
}
