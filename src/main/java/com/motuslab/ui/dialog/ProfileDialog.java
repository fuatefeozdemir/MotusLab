package com.motuslab.ui.dialog;

import com.motuslab.model.User;
import com.motuslab.service.AdminService;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.UiTasks;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

public final class ProfileDialog {

    private ProfileDialog() {
    }

    public static void show(Window owner, User currentUser, AdminService adminService) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Profilim");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.setResizable(true);
        UiHelper.styleDialog(dialog);

        Label name = new Label(displayName(currentUser));
        name.getStyleClass().add("ml-page-title");
        name.setWrapText(true);
        Label username = new Label("@" + currentUser.getUsername());
        username.getStyleClass().add("ml-text-secondary");
        VBox summary = new VBox(3, name, username);

        TextField nameField = new TextField(currentUser.getFullName() == null ? "" : currentUser.getFullName());
        TextField emailField = new TextField(currentUser.getEmail());
        Label accountFeedback = new Label();
        accountFeedback.setWrapText(true);
        UiHelper.clearFeedback(accountFeedback);
        Button save = new Button("Kaydet");
        save.getStyleClass().add("ml-btn-primary");
        VBox account = new VBox(10, field("Ad Soyad", nameField), field("E-posta", emailField), save, accountFeedback);
        account.getStyleClass().add("ml-card");

        PasswordField currentPassword = new PasswordField();
        PasswordField newPassword = new PasswordField();
        PasswordField confirmPassword = new PasswordField();
        Button changePassword = new Button("Şifreyi Güncelle");
        changePassword.getStyleClass().add("ml-btn-primary");
        Label passwordFeedback = new Label();
        passwordFeedback.setWrapText(true);
        UiHelper.clearFeedback(passwordFeedback);
        VBox passwordFields = new VBox(10, field("Mevcut Şifre", currentPassword),
                field("Yeni Şifre (en az 6 karakter)", newPassword), field("Yeni Şifreyi Onayla", confirmPassword),
                changePassword, passwordFeedback);
        TitledPane password = new TitledPane("Şifreyi Değiştir", passwordFields);
        password.setExpanded(false);
        password.setAnimated(false);

        VBox sections = new VBox(12, summary, account, password);
        ScrollPane scroll = new ScrollPane(sections);
        scroll.getStyleClass().add("ml-scroll-pane");
        scroll.setFitToWidth(true);
        scroll.setPrefViewportWidth(370);
        scroll.setPrefViewportHeight(400);
        dialog.getDialogPane().setContent(scroll);
        dialog.setOnCloseRequest(event -> {
            if (sections.isDisable()) {
                event.consume();
            }
        });

        save.setOnAction(event -> {
            String requestedName = nameField.getText();
            String requestedEmail = emailField.getText();
            submit(sections, accountFeedback, () -> adminService.updateOwnProfile(requestedName, requestedEmail), () -> {
                name.setText(displayName(currentUser));
                nameField.setText(currentUser.getFullName() == null ? "" : currentUser.getFullName());
                emailField.setText(currentUser.getEmail());
                UiHelper.setFeedback(accountFeedback, "Profil kaydedildi.", false);
            });
        });
        changePassword.setOnAction(event -> {
            String current = currentPassword.getText();
            String next = newPassword.getText();
            String confirmation = confirmPassword.getText();
            submit(sections, passwordFeedback, () -> adminService.changeOwnPassword(current, next, confirmation), () -> {
                currentPassword.clear();
                newPassword.clear();
                confirmPassword.clear();
                UiHelper.setFeedback(passwordFeedback, "Şifre güncellendi.", false);
            });
        });

        dialog.showAndWait();
    }

    private static VBox field(String text, TextField input) {
        Label label = new Label(text);
        label.setLabelFor(input);
        return new VBox(5, label, input);
    }

    private static String displayName(User user) {
        String fullName = user.getFullName();
        return fullName == null || fullName.isBlank() ? "Hesap Bilgileri" : fullName;
    }

    private static void submit(VBox sections, Label feedback, Runnable work, Runnable onSuccess) {
        sections.setDisable(true);
        UiHelper.setFeedback(feedback, "Kaydediliyor…", false);
        UiTasks.run(() -> {
            work.run();
            return null;
        }, ignored -> {
            sections.setDisable(false);
            onSuccess.run();
        }, error -> {
            sections.setDisable(false);
            UiHelper.setFeedback(feedback, UiTasks.errorMessage(error), true);
        });
    }
}
