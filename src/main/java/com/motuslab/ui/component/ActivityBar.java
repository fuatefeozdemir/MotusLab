package com.motuslab.ui.component;

import com.motuslab.model.User;
import com.motuslab.ui.UiHelper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

public class ActivityBar extends VBox {

    public enum Item {
        EXPLORER,
        INSPECTOR,
        DRAWER,
        MANAGEMENT
    }

    private final Map<Item, Button> buttons = new EnumMap<>(Item.class);
    private final Map<Item, FontIcon> icons = new EnumMap<>(Item.class);

    public ActivityBar(User currentUser, Consumer<Item> onSelect) {
        super(4);
        getStyleClass().add("ml-activity-bar");
        setAlignment(Pos.TOP_CENTER);

        addItem(Item.EXPLORER, Feather.FOLDER, "Explorer Paneli (Ctrl+B)", onSelect);
        addItem(Item.INSPECTOR, Feather.SLIDERS, "Parametreler Paneli (Ctrl+I)", onSelect);
        addItem(Item.DRAWER, Feather.DATABASE, "Veri & Denetim Paneli (Ctrl+J)", onSelect);

        String mgmtTip = (currentUser.isAdmin() ? "Profil ve Yönetim" : "Profil")
                + " (@" + currentUser.getUsername() + ")";
        Feather mgmtIcon = currentUser.isAdmin() ? Feather.SHIELD : Feather.USER;
        addItem(Item.MANAGEMENT, mgmtIcon, mgmtTip, onSelect);

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        getChildren().addAll(
                buttons.get(Item.EXPLORER),
                spacer,
                divider(),
                buttons.get(Item.INSPECTOR),
                buttons.get(Item.DRAWER),
                divider(),
                buttons.get(Item.MANAGEMENT)
        );
    }

    public void setExplorerOpen(boolean open) {
        setButtonState(Item.EXPLORER, open);
    }

    public void setInspectorOpen(boolean open) {
        setButtonState(Item.INSPECTOR, open);
    }

    public void setDrawerOpen(boolean open) {
        setButtonState(Item.DRAWER, open);
    }

    private void setButtonState(Item item, boolean active) {
        Button btn = buttons.get(item);
        FontIcon icon = icons.get(item);
        if (btn == null || icon == null) {
            return;
        }
        btn.getStyleClass().remove("ml-activity-btn-active");
        icon.getStyleClass().remove("ml-icon-accent");
        if (active) {
            btn.getStyleClass().add("ml-activity-btn-active");
            icon.getStyleClass().add("ml-icon-accent");
        }
    }

    private void addItem(Item item, Feather feather, String tooltipText, Consumer<Item> onSelect) {
        FontIcon icon = UiHelper.icon(feather, 18);
        Button btn = new Button("", icon);
        btn.getStyleClass().add("ml-activity-btn");
        btn.setFocusTraversable(false);
        btn.setTooltip(new Tooltip(tooltipText));
        btn.setOnAction(e -> onSelect.accept(item));

        buttons.put(item, btn);
        icons.put(item, icon);
    }

    private static Region divider() {
        Region line = new Region();
        line.getStyleClass().add("ml-activity-divider");
        VBox.setMargin(line, new Insets(4, 10, 4, 10));
        return line;
    }
}