package com.motuslab.ui.account;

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

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.message;
import static com.motuslab.ui.I18n.tr;

public final class ProfileDialog {

    private ProfileDialog() {
    }

    public static void show(Window owner, User currentUser, AdminService adminService) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner);
        bind(dialog.titleProperty(), "ui.myProfile");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.setResizable(true);
        UiHelper.styleDialog(dialog);

        Label name = new Label();
        bind(name.textProperty(), () -> displayName(currentUser));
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
        Button save = localized(new Button(), "ui.save");
        save.getStyleClass().add("ml-btn-primary");
        VBox account = new VBox(10, field("ui.fullName", nameField), field("account.email", emailField), save, accountFeedback);
        account.getStyleClass().add("ml-card");

        PasswordField currentPassword = new PasswordField();
        PasswordField newPassword = new PasswordField();
        PasswordField confirmPassword = new PasswordField();
        Button changePassword = localized(new Button(), "ui.updatePassword");
        changePassword.getStyleClass().add("ml-btn-primary");
        Label passwordFeedback = new Label();
        passwordFeedback.setWrapText(true);
        UiHelper.clearFeedback(passwordFeedback);
        VBox passwordFields = new VBox(10, field("ui.currentPassword", currentPassword),
                field("ui.newPasswordAtLeast6Characters", newPassword), field("ui.confirmNewPassword", confirmPassword),
                changePassword, passwordFeedback);
        TitledPane password = localized(new TitledPane("", passwordFields), "ui.changePassword");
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
                bind(name.textProperty(), () -> displayName(currentUser));
                nameField.setText(currentUser.getFullName() == null ? "" : currentUser.getFullName());
                emailField.setText(currentUser.getEmail());
                UiHelper.setFeedback(accountFeedback, message("ui.profileSaved"), false);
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
                UiHelper.setFeedback(passwordFeedback, message("ui.passwordUpdated"), false);
            });
        });

        dialog.showAndWait();
    }

    private static VBox field(String text, TextField input) {
        Label label = localized(new Label(), text);
        label.setLabelFor(input);
        return new VBox(5, label, input);
    }

    private static String displayName(User user) {
        String fullName = user.getFullName();
        return fullName == null || fullName.isBlank() ? tr("ui.accountDetails") : fullName;
    }

    private static void submit(VBox sections, Label feedback, Runnable work, Runnable onSuccess) {
        sections.setDisable(true);
        UiHelper.setFeedback(feedback, message("ui.saving"), false);
        UiTasks.run(() -> {
            work.run();
            return null;
        }, ignored -> {
            sections.setDisable(false);
            onSuccess.run();
        }, error -> {
            sections.setDisable(false);
            UiHelper.setFeedback(feedback, () -> UiTasks.errorMessage(error), true);
        });
    }
}
