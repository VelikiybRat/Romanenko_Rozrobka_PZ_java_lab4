package ua.kpi.comsys.vthreads;

import java.util.Arrays;

/**
 * Розподіл затримок запитів у мілісекундах.
 *
 * <p>Перцентилі рахуються методом nearest-rank: p-й перцентиль є найменшим значенням,
 * не меншим за p% усіх вимірів.
 */
public record LatencyStatistics(double p50Ms, double p95Ms, double p99Ms, double maxMs) {

    private static final double NANOS_PER_MILLI = 1_000_000.0;

    public static LatencyStatistics fromNanos(long[] latenciesNanos) {
        if (latenciesNanos == null || latenciesNanos.length == 0) {
            throw new IllegalArgumentException("latencies cannot be null or empty");
        }
        long[] sorted = latenciesNanos.clone();
        Arrays.sort(sorted);
        return new LatencyStatistics(
                percentile(sorted, 50) / NANOS_PER_MILLI,
                percentile(sorted, 95) / NANOS_PER_MILLI,
                percentile(sorted, 99) / NANOS_PER_MILLI,
                sorted[sorted.length - 1] / NANOS_PER_MILLI);
    }

    static long percentile(long[] sorted, int percent) {
        int rank = (int) Math.ceil(percent / 100.0 * sorted.length);
        return sorted[Math.max(rank, 1) - 1];
    }
}
