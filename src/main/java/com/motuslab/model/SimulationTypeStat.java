package com.motuslab.model;

public record SimulationTypeStat(
        String simulationTypeCode,
        String simulationTypeName,
        int experimentCount,
        int totalRuns,
        int completedRuns,
        int failedRuns
) {
    public String successRateText() {
        int finished = completedRuns + failedRuns;
        if (finished == 0) {
            return "-";
        }
        double rate = (completedRuns * 100.0) / finished;
        return String.format(java.util.Locale.US, "%.1f%%", rate);
    }
}
