package com.motuslab.ui.component;

import com.motuslab.model.User;
import com.motuslab.ui.UiHelper;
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
        OVERVIEW,
        EXPERIMENTS,
        PLAYBACK,
        COMPARISON,
        ARCHIVE,
        MANAGEMENT
    }

    private final Map<Item, Button> buttons = new EnumMap<>(Item.class);
    private final Map<Item, FontIcon> icons = new EnumMap<>(Item.class);

    public ActivityBar(User currentUser, Consumer<Item> onSelect, Runnable onLogout) {
        super(4);
        getStyleClass().add("ml-activity-bar");
        setAlignment(Pos.TOP_CENTER);

        addItem(Item.EXPLORER, Feather.FOLDER, "Explorer (Sol Paneli Aç/Kapat)", onSelect);
        addItem(Item.OVERVIEW, Feather.HOME, "Genel Bakış", onSelect);
        addItem(Item.EXPERIMENTS, Feather.LAYERS, "Deney Kütüphanesi", onSelect);
        addItem(Item.PLAYBACK, Feather.PLAY_CIRCLE, "Canlı Hareket Sahnesi", onSelect);
        addItem(Item.COMPARISON, Feather.GIT_MERGE, "Karşılaştırma", onSelect);
        addItem(Item.ARCHIVE, Feather.ARCHIVE, "Arşiv", onSelect);

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        String mgmtTip = currentUser.isAdmin() ? "Yönetim" : "Profil";
        Feather mgmtIcon = currentUser.isAdmin() ? Feather.SHIELD : Feather.USER;
        addItem(Item.MANAGEMENT, mgmtIcon, mgmtTip, onSelect);

        Button logoutBtn = new Button("", UiHelper.icon(Feather.LOG_OUT, 17));
        logoutBtn.getStyleClass().add("ml-activity-btn");
        logoutBtn.setFocusTraversable(false);
        logoutBtn.setTooltip(new Tooltip("Çıkış Yap"));
        logoutBtn.setOnAction(e -> onLogout.run());

        getChildren().addAll(
                buttons.get(Item.EXPLORER),
                buttons.get(Item.OVERVIEW),
                buttons.get(Item.EXPERIMENTS),
                buttons.get(Item.COMPARISON),
                buttons.get(Item.ARCHIVE),
                spacer,
                buttons.get(Item.MANAGEMENT),
                logoutBtn
        );
    }

    public void setActive(Item active) {
        for (Map.Entry<Item, Button> entry : buttons.entrySet()) {
            if (entry.getKey() == Item.EXPLORER) {
                continue;
            }
            setButtonState(entry.getKey(), entry.getKey() == active);
        }
    }

    public void setExplorerOpen(boolean open) {
        setButtonState(Item.EXPLORER, open);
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
}