package com.motuslab.ui.component;

import com.motuslab.model.Experiment;
import com.motuslab.model.RunMetric;
import com.motuslab.model.RunSample;
import com.motuslab.model.SimulationRun;
import com.motuslab.ui.UiHelper;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.ToDoubleFunction;

public class RunResultPane extends VBox {

    private static final int MAX_CHART_POINTS = 500;
    private static final double METRIC_GAP = 12;
    private static final double MIN_METRIC_WIDTH = 155;

    public RunResultPane() {
        super(16);
    }

    public void clear() {
        getChildren().clear();
    }

    public void showMessage(String message) {
        clear();
        Label label = new Label(message);
        label.setWrapText(true);
        label.getStyleClass().add("ml-text-muted");
        getChildren().setAll(label);
    }

    public void render(Experiment experiment, SimulationRun run, List<RunSample> allSamples,
                       List<RunMetric> metrics) {
        clear();

        if (run.getNotes() != null && !run.getNotes().isBlank()) {
            Label notes = new Label(run.getNotes());
            notes.getStyleClass().add("ml-text-secondary");
            notes.setWrapText(true);
            getChildren().add(notes);
        }

        if ("FAILED".equals(run.getStatus())) {
            Label err = new Label("Hata: " + (run.getErrorMessage() != null ? run.getErrorMessage() : "Bilinmeyen hata"));
            err.getStyleClass().add("ml-feedback-error");
            err.setWrapText(true);
            getChildren().add(err);
            return;
        }

        if (!metrics.isEmpty()) {
            getChildren().add(buildMetricsRow(metrics));
        }

        if (!allSamples.isEmpty()) {
            List<RunSample> chartSamples = downsample(allSamples, MAX_CHART_POINTS);
            boolean is2D = "PROJECTILE_2D".equals(experiment.getSimulationTypeCode());

            if (is2D) {
                VBox trajectoryCard = buildChartCard(
                        "Yörünge (y - x)",
                        "Cismin yatay menzil boyunca yükseklik profili · " + allSamples.size() + " örnek",
                        "Konum x (m)", "Yükseklik y (m)", "m", "m",
                        chartSamples,
                        RunSample::getPositionX,
                        s -> s.getPositionY() != null ? s.getPositionY() : 0.0,
                        360
                );
                VBox speedCard = buildChartCard(
                        "Hız Büyüklüğü - Zaman",
                        "Anlık hız vektörü büyüklüğünün zamana göre değişimi",
                        "Zaman (s)", "Hız (m/s)", "s", "m/s",
                        chartSamples,
                        RunSample::getTimeSeconds,
                        s -> Math.hypot(s.getVelocityX(), s.getVelocityY() != null ? s.getVelocityY() : 0.0),
                        270
                );
                getChildren().addAll(trajectoryCard, speedCard);
            } else {
                VBox posCard = buildChartCard(
                        "Konum - Zaman",
                        "Cismin x ekseni üzerindeki konum değişimi · " + allSamples.size() + " örnek",
                        "Zaman (s)", "Konum x (m)", "s", "m",
                        chartSamples,
                        RunSample::getTimeSeconds,
                        RunSample::getPositionX,
                        310
                );
                VBox velCard = buildChartCard(
                        "Hız - Zaman",
                        "Cismin anlık hızının zamana göre değişimi",
                        "Zaman (s)", "Hız vx (m/s)", "s", "m/s",
                        chartSamples,
                        RunSample::getTimeSeconds,
                        RunSample::getVelocityX,
                        270
                );
                getChildren().addAll(posCard, velCard);
            }
        }
    }

    private VBox buildMetricsRow(List<RunMetric> metrics) {
        List<VBox> cards = new ArrayList<>();
        for (RunMetric m : metrics) {
            Label name = new Label(formatMetricName(m.getMetricCode()));
            name.getStyleClass().add("ml-text-muted");
            name.setWrapText(true);

            Label value = new Label(String.format(Locale.US, "%.3f %s", m.getMetricValue(), m.getUnit()));
            value.getStyleClass().add("ml-metric-value");

            VBox card = new VBox(4, name, value);
            card.getStyleClass().add("ml-metric-card");
            card.setMinWidth(0);
            card.setPrefWidth(0);
            card.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(card, Priority.ALWAYS);
            cards.add(card);
        }
        VBox rows = new VBox(METRIC_GAP);
        arrangeMetricRows(rows, cards, 1);
        rows.widthProperty().addListener((obs, oldWidth, width) -> {
            int columns = metricColumns(width.doubleValue(), cards.size());
            if (columns != metricColumns(oldWidth.doubleValue(), cards.size())) {
                arrangeMetricRows(rows, cards, columns);
            }
        });
        return rows;
    }

    private static int metricColumns(double width, int count) {
        int fitting = (int) ((width + METRIC_GAP) / (MIN_METRIC_WIDTH + METRIC_GAP));
        return Math.min(count, Math.max(1, fitting));
    }

    private static void arrangeMetricRows(VBox target, List<VBox> cards, int columns) {
        List<HBox> rows = new ArrayList<>();
        for (int start = 0; start < cards.size(); start += columns) {
            HBox row = new HBox(METRIC_GAP);
            row.getChildren().addAll(cards.subList(start, Math.min(start + columns, cards.size())));
            rows.add(row);
        }
        target.getChildren().setAll(rows);
    }

    private VBox buildChartCard(
            String title, String subtitle,
            String xLabel, String yLabel,
            String xUnit, String yUnit,
            List<RunSample> samples,
            ToDoubleFunction<RunSample> xMapper,
            ToDoubleFunction<RunSample> yMapper,
            double chartHeight
    ) {
        NumberAxis xAxis = new NumberAxis();
        xAxis.setLabel(xLabel);
        xAxis.setForceZeroInRange(false);

        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel(yLabel);
        yAxis.setForceZeroInRange(false);

        LineChart<Number, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setLegendVisible(false);
        chart.setCreateSymbols(false);
        chart.setAnimated(false);
        chart.setPrefHeight(chartHeight);

        XYChart.Series<Number, Number> series = new XYChart.Series<>();
        for (RunSample s : samples) {
            series.getData().add(new XYChart.Data<>(xMapper.applyAsDouble(s), yMapper.applyAsDouble(s)));
        }
        chart.getData().add(series);

        Label titleLbl = new Label(title);
        titleLbl.getStyleClass().add("ml-section-title");
        Label subLbl = new Label(subtitle);
        subLbl.getStyleClass().add("ml-text-muted");
        VBox titleBox = new VBox(2, titleLbl, subLbl);

        Label coordLabel = new Label("—");
        coordLabel.getStyleClass().add("ml-coord-readout");

        Button zoomInBtn = new Button("", UiHelper.icon(Feather.ZOOM_IN, 13));
        zoomInBtn.getStyleClass().add("ml-icon-btn");
        zoomInBtn.setTooltip(new Tooltip("Yakınlaştır"));
        zoomInBtn.setOnAction(e -> zoomAxes(xAxis, yAxis, 0.75));

        Button zoomOutBtn = new Button("", UiHelper.icon(Feather.ZOOM_OUT, 13));
        zoomOutBtn.getStyleClass().add("ml-icon-btn");
        zoomOutBtn.setTooltip(new Tooltip("Uzaklaştır"));
        zoomOutBtn.setOnAction(e -> zoomAxes(xAxis, yAxis, 1.33));

        Button resetBtn = new Button("", UiHelper.icon(Feather.ROTATE_CCW, 13));
        resetBtn.getStyleClass().add("ml-icon-btn");
        resetBtn.setTooltip(new Tooltip("Görünümü Sıfırla"));
        resetBtn.setOnAction(e -> {
            xAxis.setAutoRanging(true);
            yAxis.setAutoRanging(true);
        });

        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);

        HBox header = new HBox(8, titleBox, sp, coordLabel, zoomInBtn, zoomOutBtn, resetBtn);
        header.setAlignment(Pos.CENTER_LEFT);

        chart.setOnMouseMoved(e -> {
            Node plot = chart.lookup(".chart-plot-background");
            if (plot == null) return;
            Point2D p = plot.sceneToLocal(e.getSceneX(), e.getSceneY());
            if (p.getX() >= 0 && p.getY() >= 0 && p.getX() <= plot.getBoundsInLocal().getWidth()
                    && p.getY() <= plot.getBoundsInLocal().getHeight()) {
                Number xVal = xAxis.getValueForDisplay(p.getX());
                Number yVal = yAxis.getValueForDisplay(p.getY());
                if (xVal != null && yVal != null) {
                    coordLabel.setText(String.format(Locale.US, "%.2f %s, %.2f %s",
                            xVal.doubleValue(), xUnit, yVal.doubleValue(), yUnit));
                }
            }
        });
        chart.setOnMouseExited(e -> coordLabel.setText("—"));

        VBox card = new VBox(8, header, chart);
        card.getStyleClass().add("ml-chart-card");
        return card;
    }

    private static void zoomAxes(NumberAxis xAxis, NumberAxis yAxis, double factor) {
        zoomAxis(xAxis, factor);
        zoomAxis(yAxis, factor);
    }

    private static void zoomAxis(NumberAxis axis, double factor) {
        double lower = axis.getLowerBound();
        double upper = axis.getUpperBound();
        double range = upper - lower;
        if (range <= 0) return;

        double center = (lower + upper) / 2.0;
        double half = (range * factor) / 2.0;

        axis.setAutoRanging(false);
        axis.setLowerBound(center - half);
        axis.setUpperBound(center + half);
        axis.setTickUnit(Math.max(1e-6, (half * 2.0) / 6.0));
    }

    private static List<RunSample> downsample(List<RunSample> samples, int maxPoints) {
        if (samples.size() <= maxPoints) return samples;
        List<RunSample> result = new ArrayList<>(maxPoints);
        double step = (double) (samples.size() - 1) / (maxPoints - 1);
        for (int i = 0; i < maxPoints; i++) {
            int idx = (int) Math.round(i * step);
            result.add(samples.get(Math.min(idx, samples.size() - 1)));
        }
        return result;
    }

    private static String formatMetricName(String code) {
        return switch (code) {
            case "total_time" -> "Toplam Süre";
            case "flight_time" -> "Uçuş Süresi";
            case "final_position" -> "Son Konum";
            case "displacement" -> "Yer Değiştirme";
            case "range" -> "Menzil";
            case "max_height" -> "Maks. Yükseklik";
            case "final_velocity" -> "Son Hız";
            case "impact_speed" -> "Çarpma Hızı";
            case "max_speed" -> "Maks. Hız";
            default -> code;
        };
    }
}
