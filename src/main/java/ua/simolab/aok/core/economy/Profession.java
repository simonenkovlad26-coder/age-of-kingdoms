package ua.simolab.aok.core.economy;

import java.util.Map;

/** Робочий цикл: витрати та результат за один цикл, максимум циклів на день. */
public record Profession(String id, Map<String, Integer> inputs, Map<String, Integer> outputs, int cyclesPerDay) {}
