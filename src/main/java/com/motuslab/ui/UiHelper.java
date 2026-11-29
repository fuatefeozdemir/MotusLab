package com.motuslab.ui;

import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.collections.ListChangeListener;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import java.io.InputStream;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

import static com.motuslab.ui.I18n.bind;

public final class UiHelper {

    private static final String APP_ICON = "/images/logo-icon.png";

    private UiHelper() {
    }

    public static FontIcon icon(Feather feather, int size) {
        FontIcon icon = new FontIcon(feather);
        icon.setIconSize(size);
        icon.getStyleClass().add("ml-icon");
        return icon;
    }

    public static FontIcon icon(Feather feather, int size, String styleClass) {
        FontIcon icon = icon(feather, size);
        icon.getStyleClass().add(styleClass);
        return icon;
    }

    public static void styleDialog(Dialog<?> dialog) {
        DialogPane pane = dialog.getDialogPane();
        UiTheme.style(pane);
        pane.getButtonTypes().forEach(type -> styleDialogButton(pane, type));
        pane.getButtonTypes().addListener((ListChangeListener<ButtonType>) change -> {
            while (change.next()) {
                change.getAddedSubList().forEach(type -> styleDialogButton(pane, type));
            }
        });
        if (dialog.getDialogPane().getScene() != null
                && dialog.getDialogPane().getScene().getWindow() instanceof Stage stage) {
            applyIcon(stage);
        } else {
            dialog.setOnShowing(e -> {
                if (dialog.getDialogPane().getScene() != null
                        && dialog.getDialogPane().getScene().getWindow() instanceof Stage stage) {
                    applyIcon(stage);
                }
            });
        }
    }

    private static void styleDialogButton(DialogPane pane, ButtonType type) {
        String key = type == ButtonType.OK ? "dialog.ok"
                : type == ButtonType.CANCEL ? "dialog.cancel"
                : type == ButtonType.CLOSE ? "dialog.close"
                : type == ButtonType.YES ? "dialog.yes"
                : type == ButtonType.NO ? "dialog.no" : null;
        if (key != null && pane.lookupButton(type) instanceof ButtonBase button) {
            bind(button.textProperty(), key);
        }
    }

    public static void showError(String headerKey, Supplier<String> message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        bind(alert.titleProperty(), "common.error");
        bind(alert.headerTextProperty(), headerKey);
        bind(alert.contentTextProperty(), message);
        styleDialog(alert);
        alert.showAndWait();
    }

    public static boolean showConfirm(String titleKey, Supplier<String> header, String contentKey) {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        bind(confirm.titleProperty(), titleKey);
        bind(confirm.headerTextProperty(), header);
        bind(confirm.contentTextProperty(), contentKey);
        styleDialog(confirm);
        return confirm.showAndWait().filter(r -> r == ButtonType.OK).isPresent();
    }

    public static boolean isShowing(Node node) {
        return node.getScene() != null && node.getScene().getWindow() != null && node.getScene().getWindow().isShowing();
    }

    public static <T> void submitDialog(Dialog<T> dialog, Callable<T> work, String errorHeaderKey) {
        dialog.getDialogPane().setDisable(true);
        dialog.setOnCloseRequest(event -> {
            if (dialog.getDialogPane().isDisabled()) {
                event.consume();
            }
        });
        UiTasks.run(work, result -> {
            dialog.getDialogPane().setDisable(false);
            dialog.setResult(result);
            dialog.close();
        }, error -> {
            dialog.getDialogPane().setDisable(false);
            showError(errorHeaderKey, () -> UiTasks.errorMessage(error));
        });
    }

    public static void setFeedback(Label label, Supplier<String> message, boolean isError) {
        bind(label.textProperty(), message);
        label.getStyleClass().removeAll("ml-feedback-error", "ml-feedback-success");
        label.getStyleClass().add(isError ? "ml-feedback-error" : "ml-feedback-success");
        label.setVisible(true);
        label.setManaged(true);
    }

    public static void clearFeedback(Label label) {
        label.textProperty().unbind();
        label.setText("");
        label.setVisible(false);
        label.setManaged(false);
    }

    private static void applyIcon(Stage stage) {
        if (!stage.getIcons().isEmpty()) {
            return;
        }
        try (InputStream is = UiHelper.class.getResourceAsStream(APP_ICON)) {
            if (is != null) {
                stage.getIcons().add(new Image(is));
            }
        } catch (Exception ignored) {
        }
    }
}
