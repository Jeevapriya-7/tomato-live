package tomato;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class DispatchRaceTest {

    public static void main(String[] args) throws InterruptedException {
        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);

        AtomicLong assignedRider = new AtomicLong(-1L);
        AtomicInteger winners = new AtomicInteger(0);
        AtomicInteger conflicts = new AtomicInteger(0);

        for (int i = 1; i <= threads; i++) {
            final long riderId = i;
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    if (assignedRider.compareAndSet(-1L, riderId)) {
                        winners.incrementAndGet();
                    } else {
                        conflicts.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }

        ready.await();
        start.countDown();
        done.await();
        pool.shutdown();

        if (winners.get() != 1 || conflicts.get() != threads - 1) {
            throw new AssertionError("Race failed: winners=" + winners.get() + ", conflicts=" + conflicts.get());
        }
        System.out.println("PASS: 1 winner, " + conflicts.get() + " conflicts out of " + threads + " parallel accepts");
    }
}