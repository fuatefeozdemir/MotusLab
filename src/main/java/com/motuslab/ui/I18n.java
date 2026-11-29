package com.motuslab.ui;

import com.motuslab.model.SimulationRun;
import com.motuslab.service.AppPreferences.Language;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.StringBinding;
import javafx.beans.property.Property;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListCell;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TableColumnBase;
import javafx.scene.control.Tooltip;

import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class I18n {
    private static final ReadOnlyObjectWrapper<Language> LANGUAGE = new ReadOnlyObjectWrapper<>(Language.TR);
    private static final ResourceBundle TURKISH = ResourceBundle.getBundle("messages", Locale.forLanguageTag("tr"));
    private static final ResourceBundle ENGLISH = ResourceBundle.getBundle("messages", Locale.ENGLISH);
    private static final List<String> BACKEND_ERROR_KEYS = TURKISH.keySet().stream()
            .filter(key -> key.startsWith("error.backend."))
            .sorted()
            .toList();
    private static final Map<String, String> ERROR_KEYS = BACKEND_ERROR_KEYS.stream()
            .filter(key -> !TURKISH.getString(key).contains("%s"))
            .collect(Collectors.toUnmodifiableMap(TURKISH::getString, Function.identity()));
    private static final List<LegacyError> ERROR_TEMPLATES = BACKEND_ERROR_KEYS.stream()
            .filter(key -> TURKISH.getString(key).contains("%s"))
            .map(key -> new LegacyError(key, Pattern.compile(Arrays.stream(TURKISH.getString(key).split("%s", -1))
                    .map(Pattern::quote).collect(Collectors.joining("(.*?)")), Pattern.DOTALL)))
            .toList();
    private static volatile Language current = Language.TR;

    private record LegacyError(String key, Pattern pattern) {}

    private I18n() {}

    public static ReadOnlyObjectProperty<Language> languageProperty() {
        return LANGUAGE.getReadOnlyProperty();
    }

    public static void useLanguage(Language language) {
        current = language;
        LANGUAGE.set(language);
    }

    public static Locale locale() {
        return current == Language.EN ? Locale.ENGLISH : Locale.forLanguageTag("tr");
    }

    private static ResourceBundle bundle() {
        return current == Language.EN ? ENGLISH : TURKISH;
    }

    public static String tr(String key, Object... args) {
        String pattern = bundle().getString(key);
        return args.length == 0 ? pattern : String.format(locale(), pattern, args);
    }

    public static Supplier<String> message(String key, Object... args) {
        return () -> tr(key, args);
    }

    public static String translateCode(String prefix, String code, String fallback) {
        String key = prefix + "." + code;
        return bundle().containsKey(key) ? tr(key) : fallback;
    }

    // Older runs store error messages as text. Translate known messages while keeping raw details.
    public static String errorText(String source) {
        if (source == null || source.isBlank()) {
            return tr("error.operation");
        }
        if (current == Language.TR) {
            return source;
        }
        String key = ERROR_KEYS.get(source);
        if (key != null) {
            return tr(key);
        }
        for (LegacyError template : ERROR_TEMPLATES) {
            var match = template.pattern().matcher(source);
            if (match.matches()) {
                Object[] args = new Object[match.groupCount()];
                for (int i = 0; i < args.length; i++) {
                    args[i] = match.group(i + 1);
                }
                return tr(template.key(), args);
            }
        }
        return source;
    }

    public static String runName(SimulationRun run) {
        String number = tr("run.number", run.getRunNumber());
        return run.getName() == null || run.getName().isBlank() ? number : number + " — " + run.getName();
    }

    public static DateTimeFormatter dateFormat(String pattern) {
        return DateTimeFormatter.ofPattern(tr(pattern), locale());
    }

    public static <T> void cells(ComboBox<T> box, Function<T, String> label) {
        box.setCellFactory(list -> textCell(label));
        box.setButtonCell(textCell(label));
    }

    private static <T> ListCell<T> textCell(Function<T, String> label) {
        return new ListCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                textProperty().unbind();
                setText(null);
                if (!empty && item != null) {
                    bind(textProperty(), () -> label.apply(item));
                }
            }
        };
    }

    public static StringBinding textBinding(Supplier<String> value) {
        return Bindings.createStringBinding(value::get, languageProperty());
    }

    public static void bind(Property<String> property, String key, Object... args) {
        bind(property, message(key, args));
    }

    public static void bind(Property<String> property, Supplier<String> value) {
        property.bind(textBinding(value));
    }

    public static void observe(Node owner, Runnable update) {
        ChangeListener<Language> listener = (obs, before, after) -> update.run();
        WeakChangeListener<Language> weak = new WeakChangeListener<>(listener);
        owner.getProperties().put(weak, listener);
        languageProperty().addListener(weak);
    }

    public static <T extends Labeled> T localized(T control, String key, Object... args) {
        bind(control.textProperty(), key, args);
        return control;
    }

    public static <T extends MenuItem> T localized(T control, String key) {
        bind(control.textProperty(), key);
        return control;
    }

    public static <T extends TableColumnBase<?, ?>> T localized(T control, String key) {
        bind(control.textProperty(), key);
        return control;
    }

    public static Tab localized(Tab control, String key) {
        bind(control.textProperty(), key);
        return control;
    }

    public static Tooltip localized(Tooltip control, String key) {
        bind(control.textProperty(), key);
        return control;
    }
}
