package com.motuslab.service;

import com.motuslab.dao.ExperimentDao;
import com.motuslab.dao.ExperimentMemberDao;
import com.motuslab.dao.SimulationTypeDao;
import com.motuslab.dao.UserDao;
import com.motuslab.exception.AuthorizationException;
import com.motuslab.model.Experiment;
import com.motuslab.model.ParameterDefinition;
import com.motuslab.model.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExperimentRunPermissionTest {
    private static final int EXPERIMENT_ID = 3;
    private static final int TYPE_ID = 7;
    private static final int PARAMETER_ID = 10;
    private static final int ADMIN_ID = 42;

    private final User admin = new User();
    private final Experiment experiment = new Experiment();
    private String membership;
    private int writes;

    private final ExperimentDao experiments = new ExperimentDao() {
        @Override
        public Optional<Experiment> findById(int experimentId) {
            assertEquals(EXPERIMENT_ID, experimentId);
            return Optional.of(experiment);
        }

        @Override
        public void updateParameters(int experimentId, int simulationTypeId, Map<Integer, Double> values) {
            assertEquals(EXPERIMENT_ID, experimentId);
            assertEquals(TYPE_ID, simulationTypeId);
            assertEquals(Map.of(PARAMETER_ID, 12.0), values);
            writes++;
        }
    };

    private final ExperimentMemberDao members = new ExperimentMemberDao() {
        @Override
        public Optional<String> findPermission(int experimentId, int userId) {
            assertEquals(EXPERIMENT_ID, experimentId);
            assertEquals(ADMIN_ID, userId);
            return Optional.ofNullable(membership);
        }
    };

    private final ExperimentMemberService access = new ExperimentMemberService(members, experiments, new UserDao());
    private final ExperimentService experimentService = new ExperimentService(experiments, new SimulationTypeDao() {
        @Override
        public List<ParameterDefinition> findParametersBySimulationTypeId(int simulationTypeId) {
            assertEquals(TYPE_ID, simulationTypeId);
            ParameterDefinition definition = new ParameterDefinition();
            definition.setId(PARAMETER_ID);
            return List.of(definition);
        }
    }, members);

    ExperimentRunPermissionTest() {
        admin.setId(ADMIN_ID);
        admin.setRoleName("ADMIN");
        experiment.setId(EXPERIMENT_ID);
        experiment.setSimulationTypeId(TYPE_ID);
        experiment.setOwnerId(1);
    }

    @ParameterizedTest
    @CsvSource(value = {"NONE, false", "VIEW, false", "RUN, true", "EDIT, true"}, nullValues = "NONE")
    void administratorRunAccessFollowsMembership(String permission, boolean canRun) throws Exception {
        membership = permission;
        SessionManager.withUser(admin, () -> {
            assertEquals(new ExperimentMemberService.ExperimentAccess("OWNER", canRun), access.getAccess(experiment));
            Map<Integer, Double> values = Map.of(PARAMETER_ID, 12.0);
            if (canRun) {
                experimentService.updateExperimentParametersForRun(EXPERIMENT_ID, values);
                assertEquals(1, writes);
            } else {
                assertThrows(AuthorizationException.class,
                        () -> experimentService.updateExperimentParametersForRun(EXPERIMENT_ID, values));
                assertEquals(0, writes);
            }
            return null;
        });
    }

    @Test
    void revokedMembershipBlocksRunSaveButAllowsStandaloneSave() throws Exception {
        membership = "EDIT";
        SessionManager.withUser(admin, () -> {
            assertTrue(access.getAccess(experiment).canRun());
            membership = "VIEW";

            Map<Integer, Double> values = Map.of(PARAMETER_ID, 12.0);
            assertThrows(AuthorizationException.class,
                    () -> experimentService.updateExperimentParametersForRun(EXPERIMENT_ID, values));
            assertEquals(0, writes);
            experimentService.updateExperimentParameters(EXPERIMENT_ID, values);
            assertEquals(1, writes);
            return null;
        });
    }

    @Test
    void administratorWhoOwnsExperimentCanRunWithoutMembershipUnlessArchived() throws Exception {
        experiment.setOwnerId(ADMIN_ID);
        SessionManager.withUser(admin, () -> {
            assertTrue(access.getAccess(experiment).canRun());
            experimentService.updateExperimentParametersForRun(EXPERIMENT_ID, Map.of(PARAMETER_ID, 12.0));
            assertEquals(1, writes);
            experiment.setArchived(true);
            assertFalse(access.getAccess(experiment).canRun());
            return null;
        });
    }
}
