package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BookingConcurrencyTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void coSoDuLieuTuChanSoGheAm() {
        assertThrows(DataAccessException.class, () ->
                jdbcTemplate.update("UPDATE showtimes SET available_seats = -1 WHERE id = 7"));
    }

    @Test
    void datVeDongThoiCungLucLanThanhToanLoiKhongBanVuotGhe() throws Exception {
        // Suất 7 có price = 90000, available_seats = 8.
        // Tạo 1 suất riêng qua SQL hoặc kiểm soát trạng thái suất 7 và suất 14:
        // Suất 7: 8 ghế, gửi 12 request qty=1 (hợp lệ) + 3 request qty=5 cho suất 14?
        // Dùng suất 14 (price = 250000, available_seats = 40 -> đặt tạm available_seats = 5 để test lẫn cả 402 và 409 trên CÙNG suất!)
        jdbcTemplate.update("UPDATE showtimes SET available_seats = 5 WHERE id = 14");

        // Request hợp lệ trên suất 14: customerId=2 (STANDARD), quantity=1 -> 250000 (201 đến khi hết 5 ghế, sau đó 409)
        // Request lỗi thanh toán trên suất 14: customerId=2 (STANDARD), quantity=5 -> 1250000 > 1.000.000 (402 khi còn 5 ghế hoặc 409 khi hết ghế)
        int validThreads = 10;
        int failingPaymentThreads = 2;
        int totalThreads = validThreads + failingPaymentThreads;

        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < totalThreads; i++) {
            final int qty = (i < failingPaymentThreads) ? 5 : 1;
            Callable<Integer> task = () -> {
                ready.countDown();
                start.await();
                MvcResult res = mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"customerId\": 2, \"showtimeId\": 14, \"quantity\": " + qty + "}"))
                        .andReturn();
                return res.getResponse().getStatus();
            };
            futures.add(pool.submit(task));
        }

        ready.await();
        start.countDown();

        int createdCount = 0;
        int notEnoughSeatsCount = 0;
        int paymentFailedCount = 0;
        for (Future<Integer> f : futures) {
            int code = f.get();
            if (code == 201) {
                createdCount++;
            } else if (code == 409) {
                notEnoughSeatsCount++;
            } else if (code == 402) {
                paymentFailedCount++;
            } else {
                throw new AssertionError("Mã trạng thái không mong đợi: " + code);
            }
        }
        pool.shutdown();

        // Đảm bảo bán đúng 5 vé hợp lệ, không từ chối nhầm, không bán vượt
        assertEquals(5, createdCount);
        assertEquals(totalThreads, createdCount + notEnoughSeatsCount + paymentFailedCount);

        Integer remainingSeats = jdbcTemplate.queryForObject(
                "SELECT available_seats FROM showtimes WHERE id = 14", Integer.class);
        Integer soldQty = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = 14 AND status = 'CONFIRMED'",
                Integer.class);
        Integer missingRefCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = 14 AND status = 'CONFIRMED' AND payment_ref IS NULL",
                Integer.class);

        assertEquals(0, remainingSeats);
        assertEquals(5, soldQty);
        assertEquals(0, missingRefCount);
        assertTrue(remainingSeats >= 0);
    }

    @Test
    void datVeDongThoiHaiSuatKhacNhauKhongChanNhauVaKhongBanVuot() throws Exception {
        jdbcTemplate.update("UPDATE showtimes SET available_seats = 3 WHERE id = 11");
        jdbcTemplate.update("UPDATE showtimes SET available_seats = 4 WHERE id = 13");

        int perShowtimeThreads = 6;
        int totalThreads = perShowtimeThreads * 2;
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> s11Futures = new ArrayList<>();
        List<Future<Integer>> s13Futures = new ArrayList<>();

        for (int i = 0; i < perShowtimeThreads; i++) {
            s11Futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"customerId\": 2, \"showtimeId\": 11, \"quantity\": 1}"))
                        .andReturn().getResponse().getStatus();
            }));
            s13Futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"customerId\": 2, \"showtimeId\": 13, \"quantity\": 1}"))
                        .andReturn().getResponse().getStatus();
            }));
        }

        ready.await();
        start.countDown();

        long s11Created = 0;
        for (Future<Integer> f : s11Futures) {
            if (f.get() == 201) {
                s11Created++;
            }
        }
        long s13Created = 0;
        for (Future<Integer> f : s13Futures) {
            if (f.get() == 201) {
                s13Created++;
            }
        }
        pool.shutdown();

        assertEquals(3, s11Created);
        assertEquals(4, s13Created);
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT available_seats FROM showtimes WHERE id = 11", Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT available_seats FROM showtimes WHERE id = 13", Integer.class));
    }
}
