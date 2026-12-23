package tomato;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fires parallel HTTP POST requests against the real accept() endpoint.
 * Usage:
 *   java DispatchRaceTest <baseUrl> <riderId> <offerId> <jwtToken> [threads]
 */
public class DispatchRaceTest {
    public static void main(String[] args) throws InterruptedException {
        if (args.length < 4) {
            System.out.println("Usage: java DispatchRaceTest <baseUrl> <riderId> <offerId> <jwtToken> [threads]");
            return;
        }
        String baseUrl = args[0].replaceAll("/+$", "");
        String riderId = args[1];
        String offerId = args[2];
        String token = args[3];
        int threads = args.length >= 5 ? Integer.parseInt(args[4]) : 10;

        String url = baseUrl + "/api/riders/" + riderId + "/offers/" + offerId + "/accept";
        HttpClient client = HttpClient.newHttpClient();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);

        AtomicInteger ok200 = new AtomicInteger();
        AtomicInteger conflict409 = new AtomicInteger();
        AtomicInteger other = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .header("Authorization", "Bearer " + token)
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build();
                    HttpResponse<String> res = client.send(req, HttpResponse.BodyHandlers.ofString());
                    if (res.statusCode() == 200) ok200.incrementAndGet();
                    else if (res.statusCode() == 409) conflict409.incrementAndGet();
                    else other.incrementAndGet();
                } catch (Exception e) {
                    other.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }

        ready.await();
        start.countDown();
        done.await();
        pool.shutdown();

        System.out.println("Results: 200=" + ok200.get() + ", 409=" + conflict409.get() + ", other=" + other.get());
        if (ok200.get() > 1) {
            throw new AssertionError("DOUBLE ASSIGNMENT DETECTED: " + ok200.get() + " winners!");
        }
        System.out.println("PASS: Zero double assignments under " + threads + " parallel accept() calls.");
    }
}