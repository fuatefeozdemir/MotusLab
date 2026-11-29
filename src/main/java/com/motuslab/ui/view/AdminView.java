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

import java.util.function.Supplier;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.cells;
import static com.motuslab.ui.I18n.dateFormat;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.message;
import static com.motuslab.ui.I18n.textBinding;
import static com.motuslab.ui.I18n.tr;
import static com.motuslab.ui.I18n.translateCode;

public final class AdminView extends TabPane {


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

        Tab users = localized(new Tab("", buildAdminSection()), "ui.users");
        Tab stats = localized(new Tab("", buildStatsSection()), "ui.systemStatistics");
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
        Label sectionTitle = localized(new Label(), "ui.systemStatisticsBySimulationType");
        sectionTitle.getStyleClass().add("ml-section-title");

        statsTable = new TableView<>();
        statsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(statsTable, Priority.ALWAYS);

        TableColumn<SimulationTypeStat, String> typeCol = localized(new TableColumn<>(), "simulation.type");
        typeCol.setCellValueFactory(c -> textBinding(() -> translateCode("simulation", c.getValue().simulationTypeCode(), c.getValue().simulationTypeName())));

        TableColumn<SimulationTypeStat, String> expCol = localized(new TableColumn<>(), "ui.experiments");
        expCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().experimentCount())));

        TableColumn<SimulationTypeStat, String> totalCol = localized(new TableColumn<>(), "ui.totalRuns");
        totalCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().totalRuns())));

        TableColumn<SimulationTypeStat, String> compCol = localized(new TableColumn<>(), "ui.completed");
        compCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().completedRuns())));

        TableColumn<SimulationTypeStat, String> failCol = localized(new TableColumn<>(), "ui.failed");
        failCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().failedRuns())));

        TableColumn<SimulationTypeStat, String> rateCol = localized(new TableColumn<>(), "ui.successRate");
        rateCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().successRateText()));

        statsTable.getColumns().addAll(typeCol, expCol, totalCol, compCol, failCol, rateCol);

        VBox card = new VBox(12, sectionTitle, statsTable);
        card.getStyleClass().add("ml-card");
        return card;
    }

    private VBox buildAdminSection() {
        Label sectionTitle = localized(new Label(), "ui.userManagement");
        sectionTitle.getStyleClass().add("ml-section-title");

        userTable = new TableView<>();
        userTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        userTable.setPlaceholder(localized(new Label(), "ui.loadingUsers"));
        VBox.setVgrow(userTable, Priority.ALWAYS);

        TableColumn<User, String> usernameCol = localized(new TableColumn<>(), "ui.username");
        usernameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getUsername()));

        TableColumn<User, String> fullNameCol = localized(new TableColumn<>(), "ui.fullName");
        fullNameCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getFullName() != null ? c.getValue().getFullName() : "-"));

        TableColumn<User, String> emailCol = localized(new TableColumn<>(), "account.email");
        emailCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEmail()));

        TableColumn<User, String> roleCol = localized(new TableColumn<>(), "ui.role");
        roleCol.setCellValueFactory(c -> textBinding(() -> translateCode("role", c.getValue().getRoleName(), c.getValue().getRoleName())));

        TableColumn<User, String> statusCol = localized(new TableColumn<>(), "ui.status");
        statusCol.setCellValueFactory(c -> textBinding(() -> tr(c.getValue().isActive() ? "user.active" : "user.inactive")));

        TableColumn<User, String> lastLoginCol = localized(new TableColumn<>(), "ui.lastSignin");
        lastLoginCol.setCellValueFactory(c -> textBinding(() -> c.getValue().getLastLoginAt() != null
                ? c.getValue().getLastLoginAt().format(dateFormat("date.time")) : "-"));

        userTable.getColumns().addAll(usernameCol, fullNameCol, emailCol, roleCol, statusCol, lastLoginCol);

        roleBox = new ComboBox<>();
        cells(roleBox, role -> translateCode("role", role, role));
        roleBox.setPrefWidth(150);

        updateRoleBtn = localized(new Button(), "ui.updateRole");
        updateRoleBtn.getStyleClass().add("ml-btn-secondary");

        toggleActiveBtn = new Button(tr("ui.deactivate"));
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
                        message("account.roleUpdated", selected.getUsername()));
            }
        });

        toggleActiveBtn.setOnAction(e -> {
            User selected = userTable.getSelectionModel().getSelectedItem();
            if (selected != null) {
                boolean targetActive = !selected.isActive();
                runUserChange(selected, () -> adminService.setUserActive(selected.getId(), targetActive),
                        message(targetActive ? "account.activated" : "account.deactivated", selected.getUsername()));
            }
        });

        HBox controls = new HBox(10, localized(new Label(), "admin.roleLabel"), roleBox, updateRoleBtn, toggleActiveBtn);
        controls.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12, sectionTitle, userTable, controls, feedbackLabel);
        card.getStyleClass().add("ml-card");
        return card;
    }

    private void runUserChange(User target, Runnable work, Supplier<String> message) {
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
        statsTable.setPlaceholder(localized(new Label(), "ui.loadingStatistics"));
        UiTasks.run(adminService::getSimulationTypeStats, stats -> {
            statsLoading = false;
            statsLoaded = true;
            if (UiHelper.isShowing(this)) {
                statsTable.setPlaceholder(localized(new Label(), "ui.noStatisticsToDisplay"));
                statsTable.setItems(FXCollections.observableArrayList(stats));
            }
        }, error -> {
            statsLoading = false;
            Label problem = new Label();
            bind(problem.textProperty(), () -> UiTasks.errorMessage(error));
            statsTable.setPlaceholder(problem);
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
            userTable.setPlaceholder(localized(new Label(), "ui.userNotFound"));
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
            UiHelper.setFeedback(feedback, () -> UiTasks.errorMessage(error), true);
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
            bind(toggleActiveBtn.textProperty(), selected.isActive() ? "ui.deactivate" : "ui.activate");
            toggleActiveBtn.getStyleClass().removeAll("ml-btn-danger", "ml-btn-primary");
            toggleActiveBtn.getStyleClass().add(selected.isActive() ? "ml-btn-danger" : "ml-btn-primary");
        }
    }
}
