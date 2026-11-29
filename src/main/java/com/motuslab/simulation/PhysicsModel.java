package com.motuslab.simulation;

import com.motuslab.exception.ValidationException;

import java.util.Map;

public interface PhysicsModel {
    int MAX_STEPS = 50_000;

    SimulationResult simulate(Map<String, Double> params);

    static double require(Map<String, Double> params, String key) {
        if (params == null) {
            throw new ValidationException("Simülasyon parametreleri boş olamaz.");
        }
        Double val = params.get(key);
        if (val == null || Double.isNaN(val) || Double.isInfinite(val)) {
            throw new ValidationException("Eksik veya geçersiz parametre: " + key);
        }
        return val;
    }
}