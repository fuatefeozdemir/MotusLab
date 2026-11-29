package com.motuslab.ui.component;

import com.motuslab.model.User;
import com.motuslab.ui.UiHelper;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.stage.Screen;
import javafx.stage.Stage;
import org.kordamp.ikonli.feather.Feather;

import java.io.InputStream;
import java.util.List;
import java.util.function.Consumer;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.localized;

public class WindowTitleBar extends HBox {

    private static final String APP_ICON = "/images/logo-icon.png";
    private static final String PROP_MAXIMIZED = "ml.maximized";
    private static final String PROP_RESTORE_BOUNDS = "ml.restoreBounds";

    private double dragOffsetX;
    private double dragOffsetY;
    private boolean windowDrag;
    private final Button commandButton;
    private Node focusBeforeCommandPress;

    public WindowTitleBar(Stage stage, String titleText) {
        this(stage, titleText, null, null, null, null, null, null);
    }

    public WindowTitleBar(
            Stage stage,
            String titleText,
            User currentUser,
            Runnable onProfile,
            Runnable onAdmin,
            Runnable onLogout,
            Runnable onSettings,
            Consumer<Node> onCommandPalette
    ) {
        super(8);
        getStyleClass().add("ml-titlebar");
        setAlignment(Pos.CENTER_LEFT);

        try (InputStream is = getClass().getResourceAsStream(APP_ICON)) {
            if (is != null) {
                ImageView iconView = new ImageView(new Image(is));
                iconView.setFitWidth(16);
                iconView.setFitHeight(16);
                iconView.setPreserveRatio(true);
                iconView.setSmooth(true);
                getChildren().add(iconView);
            }
        } catch (Exception ignored) {
        }

        Label titleLabel = new Label(titleText);
        titleLabel.getStyleClass().add("ml-titlebar-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        getChildren().addAll(titleLabel, spacer);

        if (currentUser != null) {
            if (onSettings != null) {
                Button settingsBtn = new Button("", UiHelper.icon(Feather.SETTINGS, 14));
                settingsBtn.getStyleClass().addAll("ml-win-btn", "ml-settings-btn");
                bind(settingsBtn.accessibleTextProperty(), "settings.title");
                settingsBtn.setTooltip(localized(new Tooltip(), "settings.title"));
                settingsBtn.setOnAction(e -> onSettings.run());
                getChildren().add(settingsBtn);
            }

            getChildren().add(createAccountMenu(currentUser, onProfile, onAdmin, onLogout));

            Region sep = new Region();
            sep.getStyleClass().add("ml-titlebar-sep");
            getChildren().add(sep);
        }

        Button minBtn = new Button("", UiHelper.icon(Feather.MINUS, 14));
        minBtn.getStyleClass().add("ml-win-btn");
        minBtn.setFocusTraversable(false);
        minBtn.setOnAction(e -> stage.setIconified(true));

        Button maxBtn = new Button("", UiHelper.icon(isCustomMaximized(stage) ? Feather.COPY : Feather.SQUARE, 12));
        maxBtn.getStyleClass().add("ml-win-btn");
        maxBtn.setFocusTraversable(false);
        maxBtn.setOnAction(e -> {
            toggleMaximize(stage);
            updateMaxIcon(stage, maxBtn);
        });

        Button closeBtn = new Button("", UiHelper.icon(Feather.X, 14));
        closeBtn.getStyleClass().addAll("ml-win-btn", "ml-win-btn-close");
        closeBtn.setFocusTraversable(false);
        closeBtn.setOnAction(e -> stage.close());

        getChildren().addAll(minBtn, maxBtn, closeBtn);

        commandButton = onCommandPalette == null ? null : createCommandButton(onCommandPalette);
        if (commandButton != null) {
            getChildren().add(commandButton);
        }

        addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            windowDrag = e.getButton() == MouseButton.PRIMARY && !targetsButton(e.getTarget());
            dragOffsetX = e.getSceneX();
            dragOffsetY = e.getSceneY();
        });
        addEventFilter(MouseEvent.MOUSE_RELEASED, e -> windowDrag = false);

        setOnMouseDragged(e -> {
            if (!windowDrag || !e.isPrimaryButtonDown()) {
                return;
            }
            if (isCustomMaximized(stage)) {
                double ratio = e.getSceneX() / Math.max(1.0, stage.getWidth());
                restoreBounds(stage);
                updateMaxIcon(stage, maxBtn);
                dragOffsetX = stage.getWidth() * ratio;
            }
            stage.setX(e.getScreenX() - dragOffsetX);
            stage.setY(e.getScreenY() - dragOffsetY);
        });

        setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !targetsButton(e.getTarget())) {
                toggleMaximize(stage);
                updateMaxIcon(stage, maxBtn);
            }
        });
    }

    private MenuButton createAccountMenu(User user, Runnable onProfile, Runnable onAdmin, Runnable onLogout) {
        MenuButton menu = new MenuButton("", UiHelper.icon(Feather.USER, 14));
        menu.getStyleClass().addAll("ml-win-btn", "ml-account-menu");
        bind(menu.accessibleTextProperty(), "account.menu", user.getUsername());
        Tooltip tip = new Tooltip();
        tip.textProperty().bind(menu.accessibleTextProperty());
        menu.setTooltip(tip);

        MenuItem profile = localized(new MenuItem("", UiHelper.icon(Feather.USER, 14)), "ui.myProfile");
        profile.setOnAction(event -> onProfile.run());
        menu.getItems().add(profile);
        if (user.isAdmin()) {
            MenuItem admin = localized(new MenuItem("", UiHelper.icon(Feather.SHIELD, 14)), "ui.administration");
            admin.setOnAction(event -> onAdmin.run());
            menu.getItems().add(admin);
        }
        MenuItem logout = localized(new MenuItem("", UiHelper.icon(Feather.LOG_OUT, 14)), "ui.signOut");
        logout.setOnAction(event -> onLogout.run());
        menu.getItems().addAll(new SeparatorMenuItem(), logout);
        return menu;
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        if (commandButton != null) {
            double width = commandButton.prefWidth(-1);
            double height = commandButton.prefHeight(width);
            commandButton.resizeRelocate(snapPositionX((getWidth() - width) / 2),
                    snapPositionY((getHeight() - height) / 2), width, height);
        }
    }

    private Button createCommandButton(Consumer<Node> onCommandPalette) {
        Button button = localized(new Button("", UiHelper.icon(Feather.SEARCH, 13)), "ui.searchExperimentsOrCommandsCtrlp");
        button.getStyleClass().add("ml-command-trigger");
        button.setManaged(false);
        button.textProperty().addListener((obs, before, after) -> requestLayout());
        button.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> focusBeforeCommandPress = focusOwner());
        button.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> Platform.runLater(() -> focusBeforeCommandPress = null));
        button.setOnAction(event -> {
            Node previousFocus = focusBeforeCommandPress != null ? focusBeforeCommandPress : focusOwner();
            focusBeforeCommandPress = null;
            onCommandPalette.accept(previousFocus);
        });
        return button;
    }

    private Node focusOwner() {
        return getScene() == null ? null : getScene().getFocusOwner();
    }

    private boolean targetsButton(Object target) {
        for (Node node = target instanceof Node clicked ? clicked : null; node != null && node != this; node = node.getParent()) {
            if (node instanceof ButtonBase) {
                return true;
            }
        }
        return false;
    }

    public static void maximizeToVisualBounds(Stage stage) {
        if (!isCustomMaximized(stage) && stage.getWidth() > 0 && stage.getHeight() > 0) {
            stage.getProperties().put(PROP_RESTORE_BOUNDS,
                    new Rectangle2D(stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight()));
        }

        Rectangle2D vb = getCurrentVisualBounds(stage);
        stage.setX(vb.getMinX());
        stage.setY(vb.getMinY());
        stage.setWidth(vb.getWidth());
        stage.setHeight(vb.getHeight());
        stage.getProperties().put(PROP_MAXIMIZED, true);
    }

    public static void restoreBounds(Stage stage) {
        Rectangle2D bounds = (Rectangle2D) stage.getProperties().get(PROP_RESTORE_BOUNDS);
        stage.getProperties().put(PROP_MAXIMIZED, false);

        if (bounds != null) {
            stage.setX(bounds.getMinX());
            stage.setY(bounds.getMinY());
            stage.setWidth(bounds.getWidth());
            stage.setHeight(bounds.getHeight());
        } else {
            stage.setWidth(Math.max(1280, stage.getMinWidth()));
            stage.setHeight(Math.max(800, stage.getMinHeight()));
            stage.centerOnScreen();
        }
    }

    public static void toggleMaximize(Stage stage) {
        if (isCustomMaximized(stage)) {
            restoreBounds(stage);
        } else {
            maximizeToVisualBounds(stage);
        }
    }

    public static void resetMaximizeState(Stage stage) {
        stage.getProperties().put(PROP_MAXIMIZED, false);
        stage.getProperties().remove(PROP_RESTORE_BOUNDS);
    }

    public static boolean isCustomMaximized(Stage stage) {
        return Boolean.TRUE.equals(stage.getProperties().get(PROP_MAXIMIZED));
    }

    private static void updateMaxIcon(Stage stage, Button maxBtn) {
        maxBtn.setGraphic(UiHelper.icon(isCustomMaximized(stage) ? Feather.COPY : Feather.SQUARE, 12));
    }

    private static Rectangle2D getCurrentVisualBounds(Stage stage) {
        List<Screen> screens = Screen.getScreensForRectangle(
                stage.getX(), stage.getY(),
                Math.max(1.0, stage.getWidth()),
                Math.max(1.0, stage.getHeight())
        );
        Screen screen = screens.isEmpty() ? Screen.getPrimary() : screens.getFirst();
        return screen.getVisualBounds();
    }
}
