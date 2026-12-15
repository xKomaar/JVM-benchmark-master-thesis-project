package thesisbench.jmh;

import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import thesisbench.domain.HashComputationResult;
import thesisbench.domain.HashComputationService;

@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 2, time = 1)
@Measurement(iterations = 3, time = 1)
@Fork(1)
public class HashComputationBenchmark {

    private final HashComputationService hashComputationService = new HashComputationService();

    @Param({"64", "1024"})
    private int payloadSizeKb;

    @Param({"10000", "50000"})
    private int iterations;

    @Benchmark
    public HashComputationResult computeSha256() {
        return hashComputationService.compute(HashComputationService.SHA_256, payloadSizeKb, iterations);
    }
}
