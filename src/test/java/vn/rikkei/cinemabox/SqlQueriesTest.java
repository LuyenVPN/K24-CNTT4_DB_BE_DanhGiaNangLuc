package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class SqlQueriesTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanupPromotions() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS promotions");
    }

    @Test
    void i1PhimDaiDungKetQuaVaThuTu() throws IOException {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(readSql("sql/intern/i1_phim_dai.sql"));
        assertEquals(3, rows.size());
        assertEquals("Lời Hứa Năm Ấy", rows.get(0).get("title"));
        assertEquals("DRAMA", rows.get(0).get("genre"));
        assertEquals(115, ((Number) rows.get(0).get("duration_min")).intValue());
        assertEquals("Ba Chàng Ngốc Ở Đà Lạt", rows.get(1).get("title"));
        assertEquals("Nụ Cười Mùa Thu", rows.get(2).get("title"));
    }

    @Test
    void i2SuatTheoGiaDungKetQuaVaThuTu() throws IOException {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(readSql("sql/intern/i2_suat_theo_gia.sql"));
        assertEquals(3, rows.size());
        assertEquals("Cuộc Đua Cuối Cùng", rows.get(0).get("title"));
        assertEquals("Phòng 1", rows.get(0).get("room_name"));
        assertEquals(110000L, ((Number) rows.get(0).get("price")).longValue());
        assertNotNull(rows.get(0).get("start_time"));
        assertEquals(100000L, ((Number) rows.get(1).get("price")).longValue());
        assertEquals(90000L, ((Number) rows.get(2).get("price")).longValue());
    }

    @Test
    void i3VeDaHuyDungKetQuaVaThuTu() throws IOException {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(readSql("sql/intern/i3_ve_da_huy.sql"));
        assertEquals(2, rows.size());
        assertEquals(8L, ((Number) rows.get(0).get("booking_id")).longValue());
        assertEquals("Phạm Thu Dung", rows.get(0).get("full_name"));
        assertEquals("dung.pham@example.com", rows.get(0).get("email"));
        assertEquals("Ba Chàng Ngốc Ở Đà Lạt", rows.get(0).get("title"));
        assertNotNull(rows.get(0).get("created_at"));
        assertEquals(3L, ((Number) rows.get(1).get("booking_id")).longValue());
    }

    @Test
    void f1PromotionsTaoBangVaKiemTraRangBuoc() throws IOException {
        jdbcTemplate.execute(readSql("sql/fresher/f1_promotions.sql"));

        // Chèn hợp lệ với movie_id để trống và không truyền created_at
        jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) "
                        + "VALUES (?, ?, ?, ?, ?)",
                "SALE20", 20, null, "2026-12-01", "2026-12-01");

        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM promotions WHERE code = 'SALE20'");
        assertNotNull(row.get("id"));
        assertNotNull(row.get("created_at"));
        assertNull(row.get("movie_id"));

        // Trùng code bị chặn
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, valid_from, valid_to) VALUES (?, ?, ?, ?)",
                "SALE20", 10, "2026-12-01", "2026-12-02"));

        // discount_percent ngoài 1..50 bị chặn
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, valid_from, valid_to) VALUES (?, ?, ?, ?)",
                "ZERO", 0, "2026-12-01", "2026-12-02"));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, valid_from, valid_to) VALUES (?, ?, ?, ?)",
                "OVER50", 51, "2026-12-01", "2026-12-02"));

        // valid_to < valid_from bị chặn
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, valid_from, valid_to) VALUES (?, ?, ?, ?)",
                "BADDATE", 10, "2026-12-10", "2026-12-09"));

        // movie_id không tồn tại bị chặn
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, movie_id, valid_from, valid_to) VALUES (?, ?, ?, ?, ?)",
                "BADMOVIE", 10, 9999L, "2026-12-01", "2026-12-02"));

        // code vượt 20 ký tự bị chặn
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO promotions (code, discount_percent, valid_from, valid_to) VALUES (?, ?, ?, ?)",
                "123456789012345678901", 10, "2026-12-01", "2026-12-02"));
    }

    @Test
    void f2DoanhThuTheoPhongDungSoLieu() throws IOException {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                readSql("sql/fresher/f2_doanh_thu_theo_phong.sql"));
        assertEquals(4, rows.size());

        // Phòng 1: 4 suất (id 2,6,9,13), doanh thu CONFIRMED = 550000 + 540000 = 1090000
        Map<String, Object> phong1 = rows.stream()
                .filter(r -> "Phòng 1".equals(r.get("room_name"))).findFirst().orElseThrow();
        assertEquals(4, ((Number) phong1.get("so_suat")).intValue());
        assertEquals(1090000L, ((Number) phong1.get("doanh_thu")).longValue());

        // Kiểm tra không có doanh_thu nào null
        assertTrue(rows.stream().allMatch(r -> r.get("doanh_thu") != null));
    }

    @Test
    void f3PhimBanChayDungSoLieu() throws IOException {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                readSql("sql/fresher/f3_phim_ban_chay.sql"));
        assertEquals(3, rows.size());
        assertEquals("Biệt Đội Sấm Sét", rows.get(0).get("title"));
        assertEquals(3, ((Number) rows.get(0).get("so_luot_dat")).intValue());
        assertEquals(9, ((Number) rows.get(0).get("tong_ve")).intValue());
    }

    private String readSql(String relativePath) throws IOException {
        return Files.readString(Path.of(relativePath), StandardCharsets.UTF_8);
    }
}
