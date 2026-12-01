package vn.rikkei.cinemabox;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CustomerAndBookingApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void bookingDetailTraVeDu7TruongVa404KhiKhongTonTai() throws Exception {
        mvc.perform(get("/api/bookings/3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.customerName").value("Nguyễn Văn An"))
                .andExpect(jsonPath("$.movieTitle").value("Hành Tinh Cát Đỏ"))
                .andExpect(jsonPath("$.startTime").value("2026-12-04T20:30:00"))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(180000))
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mvc.perform(get("/api/bookings/9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void customerTaoMoiXemDanhSachVaKiemTraLoi() throws Exception {
        // Tạo hợp lệ, mặc định memberLevel STANDARD
        String validJson = """
                {
                  "fullName": "Trần Thị Thu",
                  "email": "thu.tran.test@example.com",
                  "phone": "0912345678"
                }
                """;
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fullName").value("Trần Thị Thu"))
                .andExpect(jsonPath("$.email").value("thu.tran.test@example.com"))
                .andExpect(jsonPath("$.memberLevel").value("STANDARD"));

        // Trùng email -> 409 CONFLICT
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validJson))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CONFLICT"));

        // Sai validate -> 400 VALIDATION_FAILED với details
        String invalidJson = """
                {
                  "fullName": "   ",
                  "email": "khong-phai-email",
                  "phone": "12345",
                  "memberLevel": "VIP"
                }
                """;
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details", hasSize(4)));

        // JSON hỏng -> 400 BAD_REQUEST
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        // Phân trang mặc định và sắp xếp createdAt giảm dần
        mvc.perform(get("/api/customers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.content[0].email").value("thu.tran.test@example.com"));

        // Trang vượt quá -> 200 content rỗng
        mvc.perform(get("/api/customers?page=99&size=5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));

        // Tham số sai -> 400 BAD_REQUEST
        mvc.perform(get("/api/customers?page=-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        mvc.perform(get("/api/customers?size=21"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        mvc.perform(get("/api/customers?page=abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        // Không tồn tại -> 404
        mvc.perform(get("/api/customers/9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void datVeThanhCongGiamGiaGoldVaHoanTacKhiThanhToanLoi() throws Exception {
        // Suất 14 có giá 250000, available_seats = 40
        // Khách 1 hạng GOLD đặt 2 vé: 2 * 250000 * 0.85 = 425000 -> thành công
        Integer seatsBefore = jdbcTemplate.queryForObject(
                "SELECT available_seats FROM showtimes WHERE id = 14", Integer.class);
        Integer confirmedBefore = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = 14 AND status = 'CONFIRMED'", Integer.class);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\": 1, \"showtimeId\": 14, \"quantity\": 2}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(425000))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").isNotEmpty());

        Integer seatsAfterOk = jdbcTemplate.queryForObject(
                "SELECT available_seats FROM showtimes WHERE id = 14", Integer.class);
        assertEquals(seatsBefore - 2, seatsAfterOk);

        // Khách 2 hạng STANDARD đặt 5 vé suất 14: 5 * 250000 = 1250000 > 1.000.000 -> 402 PAYMENT_FAILED
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\": 2, \"showtimeId\": 14, \"quantity\": 5}"))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        // Số ghế giữ nguyên và không thêm dòng CONFIRMED nào sau lỗi thanh toán
        Integer seatsAfterFail = jdbcTemplate.queryForObject(
                "SELECT available_seats FROM showtimes WHERE id = 14", Integer.class);
        Integer confirmedAfterFail = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = 14 AND status = 'CONFIRMED'", Integer.class);
        assertEquals(seatsAfterOk, seatsAfterFail);
        assertEquals(confirmedBefore + 1, confirmedAfterFail);
    }

    @Test
    void datVeKiemTraDuLieuSaiThieuGheVaHuyVe() throws Exception {
        // quantity ngoài 1..8 -> 400 VALIDATION_FAILED
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\": 2, \"showtimeId\": 9, \"quantity\": 9}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        // Không tồn tại khách/suất -> 404 NOT_FOUND
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\": 9999, \"showtimeId\": 9, \"quantity\": 1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        // Suất 10 có 0 ghế -> 409 NOT_ENOUGH_SEATS
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\": 2, \"showtimeId\": 10, \"quantity\": 1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        // Huỷ vé 1 (đang CONFIRMED, suất 1, quantity 2)
        Integer seatsBeforeCancel = jdbcTemplate.queryForObject(
                "SELECT available_seats FROM showtimes WHERE id = 1", Integer.class);
        mvc.perform(post("/api/bookings/1/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        Integer seatsAfterCancel = jdbcTemplate.queryForObject(
                "SELECT available_seats FROM showtimes WHERE id = 1", Integer.class);
        assertEquals(seatsBeforeCancel + 2, seatsAfterCancel);

        // Huỷ lại vé đã huỷ -> 409 INVALID_STATE
        mvc.perform(post("/api/bookings/1/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));
    }
}
