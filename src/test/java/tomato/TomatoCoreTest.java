package tomato;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

class TomatoCoreTest {

    private static String sign(String secret, String raw, long ts) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String h = HexFormat.of().formatHex(m.doFinal((ts + "." + raw).getBytes(StandardCharsets.UTF_8)));
        return "t=" + ts + ",v1=" + h;
    }

    private static Pay createPay(Orders os, Evts es, String secret) throws Exception {
        Pay pay = new Pay(os, es, new ObjectMapper());
        Field f = Pay.class.getDeclaredField("sec");
        f.setAccessible(true);
        f.set(pay, secret);
        return pay;
    }

    @Test
    void dispatchAccept_twoThreadsRace_oneWinsOneGets409() throws Exception {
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

        // Simulate DB PESSIMISTIC_WRITE row lock inside repository mock
        ReentrantLock dbRowLock = new ReentrantLock();
        when(us.lock(1L)).thenAnswer(inv -> {
            dbRowLock.lock();
            return Optional.of(rider);
        });
        when(fs.lock(10L)).thenReturn(Optional.of(offer));
        when(os.lock(100L)).thenReturn(Optional.of(order));
        when(os.active(1L)).thenReturn(0L);

        Dispatch dispatch = new Dispatch(os, fs, us, ls);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();

        for (int i = 0; i < 2; i++) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    go.await();
                    dispatch.accept(1L, 10L);
                    wins.incrementAndGet();
                } catch (ResponseStatusException ex) {
                    if (ex.getStatusCode() == HttpStatus.CONFLICT) {
                        conflicts.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    if (dbRowLock.isHeldByCurrentThread()) dbRowLock.unlock();
                }
            });
        }

        ready.await();
        go.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));

        assertEquals(1, wins.get(), "Exactly one thread must win");
        assertEquals(1, conflicts.get(), "Second thread must receive 409 CONFLICT");
        assertEquals("ACCEPTED", offer.status);
        assertEquals(1L, order.riderId);
    }

    @Test
    void webhook_wrongSignature_throws401() throws Exception {
        Orders os = mock(Orders.class);
        Evts es = mock(Evts.class);
        Pay pay = createPay(os, es, "whsec_test");

        String body = "{\"id\":\"evt_1\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":10,\"amount\":100}}";
        ResponseStatusException ex = assertThrows(
            ResponseStatusException.class,
            () -> pay.hook(body, "t=" + Instant.now().getEpochSecond() + ",v1=deadbeef")
        );
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
    }

    @Test
    void webhook_duplicateEvent_returnsDuplicate() throws Exception {
        Orders os = mock(Orders.class);
        Evts es = mock(Evts.class);
        String secret = "whsec_test";
        Pay pay = createPay(os, es, secret);

        Ord ord = new Ord();
        ord.id = 10L;
        ord.total = 250L;

        when(os.findById(10L)).thenReturn(Optional.of(ord));
        when(es.existsById("evt_dup")).thenReturn(false, true);

        String body = "{\"id\":\"evt_dup\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":10,\"amount\":250}}";
        String sig = sign(secret, body, Instant.now().getEpochSecond());

        assertEquals("processed", pay.hook(body, sig).get("status"));
        assertEquals("duplicate", pay.hook(body, sig).get("status"));
        verify(os, times(1)).pay(10L);
    }

    @Test
    void orderApi_illegalStatusTransition_throws409() {
        Orders os = mock(Orders.class);
        Users us = mock(Users.class);
        Dispatch dp = mock(Dispatch.class);
        OrderApi api = new OrderApi(os, us, dp);

        Ord ord = new Ord();
        ord.id = 5L;
        ord.customerId = 1L;
        ord.restaurantId = 2L;
        ord.riderId = 3L;
        ord.status = St.PLACED;
        when(os.findById(5L)).thenReturn(Optional.of(ord));

        var riderAuth = new UsernamePasswordAuthenticationToken(
            "3", null, List.of(new SimpleGrantedAuthority("ROLE_RIDER"))
        );
        ResponseStatusException ex = assertThrows(
            ResponseStatusException.class,
            () -> api.move(5L, new OrderApi.Move(St.DELIVERED), riderAuth)
        );
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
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
}