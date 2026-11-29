package com.motuslab.ui;

import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;
import com.motuslab.service.AppPreferences.Theme;
import javafx.application.Application;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.css.PseudoClass;
import javafx.scene.Parent;
import javafx.scene.paint.Color;

import java.util.Objects;

public final class UiTheme {

    private static final PseudoClass DARK = PseudoClass.getPseudoClass("ml-dark");
    private static final ReadOnlyObjectWrapper<Theme> THEME = new ReadOnlyObjectWrapper<>(Theme.LIGHT);
    private static final String STYLESHEET = Objects.requireNonNull(
            UiTheme.class.getResource("/css/motuslab.css")).toExternalForm();

    private static final CanvasColors LIGHT_CANVAS = new CanvasColors(
            Color.web("#FCFBF9"), Color.web("#706A75"), Color.web("#DDD5D1"),
            Color.rgb(32, 45, 62, 0.08), Color.web("#D71061"), Color.web("#547D9C"),
            Color.web("#7D0140"), Color.WHITE, Color.web("#202D3E"), 0.22);
    private static final CanvasColors DARK_CANVAS = new CanvasColors(
            Color.web("#171F2B"), Color.web("#C3BBC5"), Color.web("#53647A"),
            Color.web("#2D3C50"), Color.web("#F073A7"), Color.web("#94B9D2"),
            Color.web("#F073A7"), Color.web("#F2EBE6"), Color.web("#94B9D2"), 0.44);

    public record CanvasColors(Color background, Color text, Color border, Color grid, Color path,
                               Color velocity, Color body, Color outline, Color particles, double trailOpacity) {}

    private UiTheme() {}

    public static void apply(Theme theme) {
        Application.setUserAgentStylesheet(theme == Theme.DARK
                ? new PrimerDark().getUserAgentStylesheet() : new PrimerLight().getUserAgentStylesheet());
        THEME.set(theme);
    }

    public static void style(Parent root) {
        root.getStylesheets().add(STYLESHEET);
        observe(root, () -> root.pseudoClassStateChanged(DARK, THEME.get() == Theme.DARK));
    }

    public static void observe(Parent owner, Runnable update) {
        ChangeListener<Theme> listener = (obs, oldValue, newValue) -> update.run();
        WeakChangeListener<Theme> weakListener = new WeakChangeListener<>(listener);
        owner.getProperties().put(weakListener, listener);
        ReadOnlyObjectProperty<Theme> theme = THEME.getReadOnlyProperty();
        theme.addListener(weakListener);
        update.run();
    }

    public static CanvasColors canvasColors() {
        return THEME.get() == Theme.DARK ? DARK_CANVAS : LIGHT_CANVAS;
    }
}
