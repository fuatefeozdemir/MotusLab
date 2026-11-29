package com.motuslab.ui.view;

import com.motuslab.model.SimulationTypeStat;
import com.motuslab.model.User;
import com.motuslab.service.AdminService;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.UiTasks;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;

public final class AdminView extends TabPane {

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

    private boolean statsLoading;
    private boolean statsLoaded;

    public AdminView(User currentUser, AdminService adminService) {
        this.currentUser = currentUser;
        this.adminService = adminService;

        Tab users = new Tab("Kullanıcılar", buildAdminSection());
        Tab stats = new Tab("Sistem İstatistikleri", buildStatsSection());
        setTabClosingPolicy(TabClosingPolicy.UNAVAILABLE);
        getTabs().setAll(users, stats);
        stats.selectedProperty().addListener((obs, oldValue, selected) -> {
            if (selected && !statsLoading && !statsLoaded) {
                loadStats();
            }
        });
    }

    public void loadUsers() {
        UiTasks.run(adminService::getAllRoleNames, roles -> {
            if (UiHelper.isShowing(this)) {
                roleBox.setItems(FXCollections.observableArrayList(roles));
                syncControls();
            }
        }, error -> showError(feedbackLabel, error));
        reloadUsers();
    }

    private VBox buildStatsSection() {
        Label sectionTitle = new Label("Sistem İstatistikleri (Simülasyon Türüne Göre)");
        sectionTitle.getStyleClass().add("ml-section-title");

        statsTable = new TableView<>();
        statsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(statsTable, Priority.ALWAYS);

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
        userTable.setPlaceholder(new Label("Kullanıcılar yükleniyor…"));
        VBox.setVgrow(userTable, Priority.ALWAYS);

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

    private void loadStats() {
        statsLoading = true;
        statsTable.setPlaceholder(new Label("İstatistikler yükleniyor…"));
        UiTasks.run(adminService::getSimulationTypeStats, stats -> {
            statsLoading = false;
            statsLoaded = true;
            if (UiHelper.isShowing(this)) {
                statsTable.setPlaceholder(new Label("Gösterilecek istatistik yok."));
                statsTable.setItems(FXCollections.observableArrayList(stats));
            }
        }, error -> {
            statsLoading = false;
            statsTable.setPlaceholder(new Label(UiTasks.errorMessage(error)));
        });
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
            userTable.setPlaceholder(new Label("Kullanıcı bulunamadı."));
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
