package com.motuslab.service;

import com.motuslab.dao.ExperimentDao;
import com.motuslab.dao.ExperimentMemberDao;
import com.motuslab.dao.SimulationRunDao;
import com.motuslab.exception.ValidationException;
import com.motuslab.model.Experiment;
import com.motuslab.model.ExperimentParameter;
import com.motuslab.model.RunMetric;
import com.motuslab.model.RunParameterSnapshot;
import com.motuslab.model.SimulationRun;
import com.motuslab.model.User;
import com.motuslab.simulation.SimulationEngine;
import com.motuslab.simulation.SimulationSample;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SimulationRunServiceTest {

    @Test
    void executeExperiment_rejectsBusyExperimentBeforeCreatingRun() {
        int experimentId = 12;
        Experiment experiment = new Experiment();
        experiment.setId(experimentId);
        ExperimentDao experiments = new ExperimentDao() {
            @Override
            public Optional<Experiment> findById(int id) {
                return Optional.of(experiment);
            }
        };
        SimulationRunDao runs = new SimulationRunDao() {
            @Override
            public Optional<SimulationRun> tryRunExclusively(int id, Supplier<SimulationRun> work) {
                assertEquals(experimentId, id);
                return Optional.empty();
            }

            @Override
            public int createRunRecord(int id, int userId) {
                throw new AssertionError("A busy experiment must not create another run.");
            }
        };

        User previousUser = SessionManager.getCurrentUser();
        SessionManager.setCurrentUser(new User());
        try {
            SimulationRunService service = new SimulationRunService(
                    experiments, new ExperimentMemberDao(), runs, new SimulationEngine()
            );
            assertThrows(ValidationException.class, () -> service.executeExperiment(experimentId));
        } finally {
            SessionManager.setCurrentUser(previousUser);
        }
    }

    @Test
    void executeExperiment_usesStoredSnapshotWhenLiveParametersChange() {
        int experimentId = 12;
        int runId = 42;
        User user = new User();
        user.setId(8);
        Experiment experiment = new Experiment();
        experiment.setId(experimentId);
        experiment.setSimulationTypeCode("UNIFORM_MOTION");
        SimulationRun run = new SimulationRun();
        run.setId(runId);
        run.setExperimentId(experimentId);

        Map<String, Double> liveParameters = new HashMap<>(Map.of(
                "initial_position", 1.0, "velocity", 2.0, "duration", 2.0, "time_step", 1.0
        ));
        ExperimentDao experiments = new ExperimentDao() {
            @Override
            public Optional<Experiment> findById(int id) {
                assertEquals(experimentId, id);
                return Optional.of(experiment);
            }

            @Override
            public List<ExperimentParameter> findParametersByExperimentId(int id) {
                return liveParameters.entrySet().stream().map(entry -> {
                    ExperimentParameter parameter = new ExperimentParameter();
                    parameter.setParameterCode(entry.getKey());
                    parameter.setValue(entry.getValue());
                    return parameter;
                }).toList();
            }
        };
        SimulationRunDao runs = new SimulationRunDao() {
            private Map<String, Double> snapshot;

            @Override
            public Optional<SimulationRun> tryRunExclusively(int id, Supplier<SimulationRun> work) {
                assertEquals(experimentId, id);
                return Optional.of(work.get());
            }

            @Override
            public int createRunRecord(int id, int userId) {
                assertEquals(experimentId, id);
                assertEquals(user.getId(), userId);
                liveParameters.put("velocity", 3.0);
                snapshot = Map.copyOf(liveParameters);
                liveParameters.put("velocity", 5.0);
                run.setStatus("CREATED");
                return runId;
            }

            @Override
            public List<RunParameterSnapshot> findSnapshotsByRunId(int id) {
                assertEquals(runId, id);
                return snapshot.entrySet().stream().map(entry -> {
                    RunParameterSnapshot parameter = new RunParameterSnapshot();
                    parameter.setRunId(id);
                    parameter.setParameterCode(entry.getKey());
                    parameter.setValue(entry.getValue());
                    return parameter;
                }).toList();
            }

            @Override
            public void markRunning(int id) {
                assertEquals(runId, id);
                run.setStatus("RUNNING");
            }

            @Override
            public void saveResultsAndComplete(int id, List<SimulationSample> samples, List<RunMetric> metrics, boolean is2D) {
                assertEquals(runId, id);
                assertFalse(is2D);
                assertEquals(7.0, samples.getLast().x());
                assertEquals(7.0, metrics.stream()
                        .filter(metric -> "final_position".equals(metric.getMetricCode()))
                        .findFirst().orElseThrow().getMetricValue());
                run.setStatus("COMPLETED");
            }

            @Override
            public Optional<SimulationRun> findById(int id) {
                assertEquals(runId, id);
                return Optional.of(run);
            }
        };

        User previousUser = SessionManager.getCurrentUser();
        SessionManager.setCurrentUser(user);
        try {
            SimulationRunService service = new SimulationRunService(
                    experiments, new ExperimentMemberDao(), runs, new SimulationEngine()
            );
            assertEquals("COMPLETED", service.executeExperiment(experimentId).getStatus());
        } finally {
            SessionManager.setCurrentUser(previousUser);
        }
    }
}
