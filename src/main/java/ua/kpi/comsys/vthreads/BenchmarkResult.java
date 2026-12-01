package ua.kpi.comsys.vthreads;

/**
 * Метрики фази виконання для одного підходу.
 *
 * @param approach              назва підходу
 * @param requests              кількість запитів у фазі виконання
 * @param totalTimeMs           загальний час фази (wall-clock)
 * @param throughputOpsPerSec   пропускна здатність, запитів за секунду
 * @param latency               розподіл затримок p50/p95/p99/max
 * @param peakPlatformThreads   пік платформних потоків ОС ({@code ThreadMXBean.getPeakThreadCount()})
 * @param heapUsedMb            використана heap-пам'ять наприкінці фази
 *                              ({@code (totalMemory - freeMemory) / (1024 * 1024)})
 * @param peakHeapUsedMb        максимум використаної heap-пам'яті під час фази
 * @param failedRequests        запити, що завершилися винятком (очікується 0)
 * @param averageOffers         середня кількість пропозицій в одному результаті
 * @param emptyResults          результати без жодної пропозиції (усі 3 провайдери впали)
 */
public record BenchmarkResult(
        String approach,
        int requests,
        long totalTimeMs,
        double throughputOpsPerSec,
        LatencyStatistics latency,
        int peakPlatformThreads,
        long heapUsedMb,
        long peakHeapUsedMb,
        int failedRequests,
        double averageOffers,
        int emptyResults
) {
}
