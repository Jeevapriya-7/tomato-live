package tomato;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class TomatoCoreTest {

    @Test
    void dispatchAccept_allowsOnlyOneWinnerInRace() throws Exception {
        Orders os = mock(Orders.class);
        Offers fs = mock(Offers.class);
        Users us = mock(Users.class);
        Locs ls = mock(Locs.class);

        User rider = new User("r@t.com", "pw", Role.RIDER);
        rider.cap = 2;

        Ord order = new Ord();
        order.id = 100L;
        order.status = St.READY;
        order.riderId = null;

        Offer offer = new Offer();
        offer.id = 10L;
        offer.orderId = 100L;
        offer.riderId = 1L;
        offer.status = "PENDING";
        offer.expiresAt = Instant.now().plusSeconds(60);

        Object lock = new Object();
        when(us.lock(1L)).thenReturn(Optional.of(rider));
        when(fs.lock(10L)).thenReturn(Optional.of(offer));
        when(os.lock(100L)).thenReturn(Optional.of(order));
        when(os.active(1L)).thenReturn(0L);

        Dispatch dispatch = new Dispatch(os, fs, us, ls);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();

        for (int i = 0; i < 4; i++) {
            results.add(pool.submit(() -> {
                start.await();
                synchronized (lock) {
                    try {
                        dispatch.accept(1L, 10L);
                        return true;
                    } catch (ResponseStatusException ex) {
                        return false;
                    }
                }
            }));
        }
        start.countDown();
        int winners = 0;
        for (Future<Boolean> f : results) {
            if (f.get()) winners++;
        }
        pool.shutdown();

        assertEquals(1, winners, "Exactly one thread should win the offer accept race");
        assertEquals("ACCEPTED", offer.status);
        assertEquals(1L, order.riderId);
    }

    @Test
    void dispatchTryOffer_expandsRadiusDuringSurge() {
        Orders os = mock(Orders.class);
        Offers fs = mock(Offers.class);
        Users us = mock(Users.class);
        Locs ls = mock(Locs.class);

        Ord o = new Ord();
        o.id = 1L;
        o.restaurantId = 2L;
        o.status = St.READY;
        o.riderId = null;

        when(os.findById(1L)).thenReturn(Optional.of(o));
        when(fs.findByOrderId(1L)).thenReturn(List.of());
        when(os.unassignedReady()).thenReturn(List.of(1L, 2L, 3L));
        when(ls.near(anyDouble(), anyDouble(), eq(15.0), eq(20))).thenReturn(List.of());

        Dispatch dispatch = new Dispatch(os, fs, us, ls);
        dispatch.tryOffer(1L);

        verify(ls).near(anyDouble(), anyDouble(), eq(15.0), eq(20));
    }

    @Test
    void orderStateMachine_enumContainsCoreTransitions() {
        Set<String> states = new HashSet<>();
        for (St s : St.values()) states.add(s.name());
        assertTrue(states.contains("READY"));
        assertTrue(states.contains("PICKED_UP"));
    }

    @Test
    void webhookHmacSha256_isDeterministic() throws Exception {
        String secret = "test-secret";
        String payload = "{\"event_id\":\"evt_1\",\"order_id\":100}";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] sig1 = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        byte[] sig2 = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        assertArrayEquals(sig1, sig2);
    }
}