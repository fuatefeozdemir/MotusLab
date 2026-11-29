package com.motuslab.ui.view;

import com.motuslab.model.SimulationTypeStat;
import com.motuslab.model.User;
import com.motuslab.service.AdminService;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.UiTasks;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.scene.Node;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.time.format.DateTimeFormatter;

public class ProfileAdminView extends ScrollPane {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private final User currentUser;
    private final AdminService adminService;

    private TableView<SimulationTypeStat> statsTable;
    private TableView<User> userTable;
    private ComboBox<String> roleBox;
    private Button updateRoleBtn;
    private Button toggleActiveBtn;
    private Label feedbackLabel;
    private Task<?> usersLoad;
    private boolean changingUser;

    public ProfileAdminView(User currentUser, AdminService adminService, Runnable onLogout) {
        this.currentUser = currentUser;
        this.adminService = adminService;

        setFitToWidth(true);
        getStyleClass().add("ml-scroll-pane");

        Label title = new Label(currentUser.isAdmin() ? "Profil ve Yönetim" : "Profilim");
        title.getStyleClass().add("ml-page-title");

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);

        Button logoutBtn = new Button("Çıkış Yap", UiHelper.icon(Feather.LOG_OUT, 14, "ml-icon-danger"));
        logoutBtn.getStyleClass().add("ml-btn-danger");
        logoutBtn.setGraphicTextGap(6);
        logoutBtn.setOnAction(e -> {
            boolean ok = UiHelper.showConfirm(
                    "Oturumu Kapat",
                    "Hesaptan çıkış yapmak istediğinize emin misiniz?",
                    "Kaydedilmemiş parametre değişiklikleri varsa kaybolacaktır."
            );
            if (ok && onLogout != null) {
                onLogout.run();
            }
        });

        HBox header = new HBox(12, title, headerSpacer, logoutBtn);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox profileCard = buildProfileCard();

        VBox content = new VBox(20, header, profileCard);
        content.getStyleClass().add("ml-detail-pane");

        if (currentUser.isAdmin()) {
            content.getChildren().addAll(buildStatsSection(), buildAdminSection());
        }

        setContent(content);
    }

    public void refresh() {
        if (!currentUser.isAdmin()) {
            return;
        }
        UiTasks.run(adminService::getAllRoleNames, roles -> {
            if (UiHelper.isShowing(this)) {
                roleBox.setItems(FXCollections.observableArrayList(roles));
                syncControls();
            }
        }, error -> showError(feedbackLabel, error));
        reloadStats();
        reloadUsers();
    }

    private VBox buildProfileCard() {
        Label sectionTitle = new Label("Hesap Bilgileri");
        sectionTitle.getStyleClass().add("ml-section-title");

        Label profileFeedback = new Label();
        profileFeedback.setWrapText(true);
        UiHelper.clearFeedback(profileFeedback);

        GridPane grid = new GridPane();
        grid.setHgap(24);
        grid.setVgap(10);

        addProfileRow(grid, 0, "Kullanıcı Adı", "@" + currentUser.getUsername());
        addProfileRow(grid, 1, "E-posta", currentUser.getEmail());
        addProfileRow(grid, 2, "Rol", currentUser.getRoleName());
        addProfileRow(grid, 3, "Son Giriş", currentUser.getLastLoginAt() != null
                ? currentUser.getLastLoginAt().format(DATE_FMT) : "-");

        TextField fullNameField = new TextField(currentUser.getFullName() != null ? currentUser.getFullName() : "");
        fullNameField.setPromptText("Ad Soyad");
        fullNameField.setPrefWidth(260);

        Button saveNameBtn = new Button("Kaydet");
        saveNameBtn.getStyleClass().add("ml-btn-secondary");
        HBox nameRow = new HBox(10, fullNameField, saveNameBtn);
        saveNameBtn.setOnAction(e -> {
            String fullName = fullNameField.getText();
            runProfileChange(nameRow, profileFeedback, () -> adminService.updateOwnProfile(fullName), () -> {
                UiHelper.setFeedback(profileFeedback, "Ad soyad bilgisi güncellendi.", false);
                if (currentUser.isAdmin()) {
                    reloadUsers();
                }
            });
        });
        nameRow.setAlignment(Pos.CENTER_LEFT);
        Label nameKey = new Label("Ad Soyad");
        nameKey.getStyleClass().add("ml-text-secondary");
        grid.addRow(4, nameKey, nameRow);

        Label pwdTitle = new Label("Şifre Değiştir");
        pwdTitle.getStyleClass().add("ml-text-bold");

        PasswordField currentPwdField = new PasswordField();
        currentPwdField.setPromptText("Mevcut şifre");
        currentPwdField.setPrefWidth(190);

        PasswordField newPwdField = new PasswordField();
        newPwdField.setPromptText("Yeni şifre (en az 6 karakter)");
        newPwdField.setPrefWidth(200);

        PasswordField confirmPwdField = new PasswordField();
        confirmPwdField.setPromptText("Yeni şifre (tekrar)");
        confirmPwdField.setPrefWidth(190);

        Button changePwdBtn = new Button("Şifreyi Güncelle");
        changePwdBtn.getStyleClass().add("ml-btn-primary");
        HBox pwdRow = new HBox(10, currentPwdField, newPwdField, confirmPwdField, changePwdBtn);
        changePwdBtn.setOnAction(e -> {
            String currentPassword = currentPwdField.getText();
            String newPassword = newPwdField.getText();
            String confirmPassword = confirmPwdField.getText();
            runProfileChange(pwdRow, profileFeedback,
                    () -> adminService.changeOwnPassword(currentPassword, newPassword, confirmPassword), () -> {
                        currentPwdField.clear();
                        newPwdField.clear();
                        confirmPwdField.clear();
                        UiHelper.setFeedback(profileFeedback, "Şifreniz başarıyla güncellendi.", false);
                    });
        });
        pwdRow.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12, sectionTitle, grid, new Separator(), pwdTitle, pwdRow, profileFeedback);
        card.getStyleClass().add("ml-card");
        return card;
    }

    private void addProfileRow(GridPane grid, int row, String key, String value) {
        Label k = new Label(key);
        k.getStyleClass().add("ml-text-secondary");
        Label v = new Label(value);
        v.getStyleClass().add("ml-text-bold");
        grid.addRow(row, k, v);
    }

    private VBox buildStatsSection() {
        Label sectionTitle = new Label("Sistem İstatistikleri (Simülasyon Türüne Göre)");
        sectionTitle.getStyleClass().add("ml-section-title");

        statsTable = new TableView<>();
        statsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        statsTable.setPrefHeight(155);

        TableColumn<SimulationTypeStat, String> typeCol = new TableColumn<>("Simülasyon Türü");
        typeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().simulationTypeName()));

        TableColumn<SimulationTypeStat, String> expCol = new TableColumn<>("Deney Sayısı");
        expCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().experimentCount())));

        TableColumn<SimulationTypeStat, String> totalCol = new TableColumn<>("Toplam Çalıştırma");
        totalCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().totalRuns())));

        TableColumn<SimulationTypeStat, String> compCol = new TableColumn<>("Tamamlanan");
        compCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().completedRuns())));

        TableColumn<SimulationTypeStat, String> failCol = new TableColumn<>("Başarısız");
        failCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().failedRuns())));

        TableColumn<SimulationTypeStat, String> rateCol = new TableColumn<>("Başarı Oranı");
        rateCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().successRateText()));

        statsTable.getColumns().addAll(typeCol, expCol, totalCol, compCol, failCol, rateCol);

        VBox card = new VBox(12, sectionTitle, statsTable);
        card.getStyleClass().add("ml-card");
        return card;
    }

    private VBox buildAdminSection() {
        Label sectionTitle = new Label("Kullanıcı Yönetimi");
        sectionTitle.getStyleClass().add("ml-section-title");

        userTable = new TableView<>();
        userTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        userTable.setPrefHeight(320);

        TableColumn<User, String> usernameCol = new TableColumn<>("Kullanıcı Adı");
        usernameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getUsername()));

        TableColumn<User, String> fullNameCol = new TableColumn<>("Ad Soyad");
        fullNameCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getFullName() != null ? c.getValue().getFullName() : "-"));

        TableColumn<User, String> emailCol = new TableColumn<>("E-posta");
        emailCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEmail()));

        TableColumn<User, String> roleCol = new TableColumn<>("Rol");
        roleCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getRoleName()));

        TableColumn<User, String> statusCol = new TableColumn<>("Durum");
        statusCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isActive() ? "Aktif" : "Pasif"));

        TableColumn<User, String> lastLoginCol = new TableColumn<>("Son Giriş");
        lastLoginCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getLastLoginAt() != null ? c.getValue().getLastLoginAt().format(DATE_FMT) : "-"));

        userTable.getColumns().addAll(usernameCol, fullNameCol, emailCol, roleCol, statusCol, lastLoginCol);

        roleBox = new ComboBox<>();
        roleBox.setPrefWidth(150);

        updateRoleBtn = new Button("Rolü Güncelle");
        updateRoleBtn.getStyleClass().add("ml-btn-secondary");

        toggleActiveBtn = new Button("Pasife Al");
        feedbackLabel = new Label();
        feedbackLabel.setWrapText(true);
        UiHelper.clearFeedback(feedbackLabel);

        userTable.getSelectionModel().selectedItemProperty().addListener((obs, oldUser, newUser) -> syncControls());
        syncControls();

        updateRoleBtn.setOnAction(e -> {
            User selected = userTable.getSelectionModel().getSelectedItem();
            String role = roleBox.getValue();
            if (selected != null) {
                runUserChange(selected, () -> adminService.changeUserRole(selected.getId(), role),
                        selected.getUsername() + " kullanıcısının rolü güncellendi.");
            }
        });

        toggleActiveBtn.setOnAction(e -> {
            User selected = userTable.getSelectionModel().getSelectedItem();
            if (selected != null) {
                boolean targetActive = !selected.isActive();
                runUserChange(selected, () -> adminService.setUserActive(selected.getId(), targetActive),
                        selected.getUsername() + (targetActive ? " aktif edildi." : " pasife alındı."));
            }
        });

        HBox controls = new HBox(10, new Label("Rol:"), roleBox, updateRoleBtn, toggleActiveBtn);
        controls.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12, sectionTitle, userTable, controls, feedbackLabel);
        card.getStyleClass().add("ml-card");
        return card;
    }

    private void runProfileChange(Node controls, Label feedback, Runnable work, Runnable onSuccess) {
        controls.setDisable(true);
        UiTasks.run(() -> {
            work.run();
            return null;
        }, ignored -> {
            if (UiHelper.isShowing(this)) {
                controls.setDisable(false);
                onSuccess.run();
            }
        }, error -> {
            controls.setDisable(false);
            showError(feedback, error);
        });
    }

    private void runUserChange(User target, Runnable work, String message) {
        changingUser = true;
        syncControls();
        UiTasks.run(() -> {
            work.run();
            return null;
        }, ignored -> {
            if (UiHelper.isShowing(this)) {
                changingUser = false;
                syncControls();
                if (userTable.getSelectionModel().getSelectedItem() == target) {
                    UiHelper.setFeedback(feedbackLabel, message, false);
                }
                reloadUsers();
            }
        }, error -> {
            if (UiHelper.isShowing(this)) {
                changingUser = false;
                syncControls();
                if (userTable.getSelectionModel().getSelectedItem() == target) {
                    showError(feedbackLabel, error);
                }
            }
        });
    }

    private void reloadStats() {
        UiTasks.run(adminService::getSimulationTypeStats, stats -> {
            if (UiHelper.isShowing(this)) {
                statsTable.setItems(FXCollections.observableArrayList(stats));
            }
        }, error -> showError(feedbackLabel, error));
    }

    private void reloadUsers() {
        if (usersLoad != null) {
            usersLoad.cancel(false);
        }
        usersLoad = UiTasks.run(adminService::getAllUsers, users -> {
            if (!UiHelper.isShowing(this)) {
                return;
            }
            User selected = userTable.getSelectionModel().getSelectedItem();
            userTable.setItems(FXCollections.observableArrayList(users));
            if (selected != null) {
                users.stream().filter(user -> user.getId() == selected.getId()).findFirst()
                        .ifPresent(user -> userTable.getSelectionModel().select(user));
            }
            syncControls();
        }, error -> showError(feedbackLabel, error));
    }

    private void showError(Label feedback, Throwable error) {
        if (UiHelper.isShowing(this)) {
            UiHelper.setFeedback(feedback, UiTasks.errorMessage(error), true);
        }
    }

    private void syncControls() {
        User selected = userTable.getSelectionModel().getSelectedItem();
        boolean none = selected == null;
        boolean isSelf = !none && selected.getId() == currentUser.getId();

        boolean roleUnavailable = changingUser || none || isSelf || roleBox.getItems().isEmpty();
        roleBox.setDisable(roleUnavailable);
        updateRoleBtn.setDisable(roleUnavailable);
        toggleActiveBtn.setDisable(changingUser || none || isSelf);

        if (!none) {
            roleBox.getSelectionModel().select(selected.getRoleName());
            toggleActiveBtn.setText(selected.isActive() ? "Pasife Al" : "Aktif Et");
            toggleActiveBtn.getStyleClass().removeAll("ml-btn-danger", "ml-btn-primary");
            toggleActiveBtn.getStyleClass().add(selected.isActive() ? "ml-btn-danger" : "ml-btn-primary");
        }
    }
}
