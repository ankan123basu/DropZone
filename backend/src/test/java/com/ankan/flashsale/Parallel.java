package com.ankan.flashsale;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

public final class Parallel {

    private Parallel() {
    }

    /** Runs all tasks at once: each waits at the latch until every thread is ready. */
    public static <T> List<T> run(int tasks, IntFunction<T> task) throws Exception {
        CountDownLatch ready = new CountDownLatch(tasks);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<T>> futures = IntStream.range(0, tasks)
                    .mapToObj(i -> executor.submit((Callable<T>) () -> {
                        ready.countDown();
                        go.await();
                        return task.apply(i);
                    }))
                    .toList();
            ready.await();
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }
}
