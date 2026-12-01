package ua.kpi.comsys.vthreads;

/**
 * Параметри бенчмарку з аргументів командного рядка.
 *
 * <p>Підтримувані аргументи (усі необов'язкові):
 * <pre>
 *   --requests=N    кількість запитів у фазі виконання (за замовчуванням 10000)
 *   --warmup=N      кількість запитів прогріву (за замовчуванням 1000)
 *   --pool-size=N   розмір пулу платформних потоків для ThreadPool і CompletableFuture
 *                   (за замовчуванням 200)
 * </pre>
 */
public record BenchmarkConfig(int requests, int warmup, int poolSize) {

    public static final int DEFAULT_REQUESTS = 10_000;
    public static final int DEFAULT_WARMUP = 1_000;
    public static final int DEFAULT_POOL_SIZE = 200;

    public BenchmarkConfig {
        if (requests <= 0) {
            throw new IllegalArgumentException("requests must be greater than 0");
        }
        if (warmup < 0) {
            throw new IllegalArgumentException("warmup must not be negative");
        }
        if (poolSize <= 0) {
            throw new IllegalArgumentException("pool-size must be greater than 0");
        }
    }

    public static BenchmarkConfig defaults() {
        return new BenchmarkConfig(DEFAULT_REQUESTS, DEFAULT_WARMUP, DEFAULT_POOL_SIZE);
    }

    public static BenchmarkConfig parse(String... args) {
        int requests = DEFAULT_REQUESTS;
        int warmup = DEFAULT_WARMUP;
        int poolSize = DEFAULT_POOL_SIZE;
        for (String arg : args) {
            String[] parts = arg.split("=", 2);
            if (parts.length != 2) {
                throw new IllegalArgumentException("Expected --name=value, but was: " + arg);
            }
            int value = parseInt(parts[0], parts[1]);
            switch (parts[0]) {
                case "--requests" -> requests = value;
                case "--warmup" -> warmup = value;
                case "--pool-size" -> poolSize = value;
                default -> throw new IllegalArgumentException("Unknown argument: " + parts[0]);
            }
        }
        return new BenchmarkConfig(requests, warmup, poolSize);
    }

    private static int parseInt(String name, String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " must be an integer, but was: " + value, e);
        }
    }
}
