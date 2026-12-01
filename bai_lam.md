# Bài làm CinemaBox – Database + Backend

- Họ tên: Đặng Văn Luyện
- Mã sinh viên: PTIT-HN-181
- Lớp: CNTT4

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [ ] I1  - [ ] I2  - [ ] I3  - [ ] Endpoint GET /api/bookings/{id}
- [ ] F1  - [ ] F2  - [ ] F3  - [ ] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có): Đã thử nháp I1, I2, I3, F1 ở Pha 1; hoàn thiện toàn bộ Intern, Fresher và Junior trong Pha 2.

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

- Sử dụng khoá công bằng theo từng `showtimeId` (`ConcurrentHashMap<Long, ReentrantLock>` với `new ReentrantLock(true)`) trong `BookingService`, kết hợp câu lệnh cập nhật nguyên tử có điều kiện ở tầng CSDL (`UPDATE Showtime s SET s.availableSeats = s.availableSeats - :qty WHERE s.id = :id AND s.availableSeats >= :qty`) và ràng buộc `CHECK (available_seats >= 0)` trong `schema.sql`.
- Lý do chọn cách này thay vì giữ `@Transactional` + `PESSIMISTIC_WRITE` suốt lúc gọi `PaymentGateway.charge()` (mất ~80 ms): không làm nghẽn connection pool HikariCP hay dính `LOCK_TIMEOUT` khi nhiều request cùng lúc, các suất chiếu khác nhau vẫn xử lý song song không chặn nhau, và các request đến một suất chiếu có lỗi thanh toán sẽ không tạm giữ ghế gây từ chối nhầm `409 NOT_ENOUGH_SEATS` cho request hợp lệ khác.
- Đã kiểm chứng bằng `BookingConcurrencyTest`: kiểm tra CSDL tự chặn `available_seats < 0`, kiểm tra 12 luồng đặt đồng thời vào cùng một suất (lẫn request lỗi thanh toán `402` và hợp lệ `201`/`409`), và kiểm tra đồng thời trên 2 suất chiếu khác nhau.

### Cách bạn hoàn tác khi thanh toán lỗi

- Tách quy trình đặt vé làm 3 pha rõ ràng trong `BookingService` + `BookingPersistenceService`: (1) đọc và kiểm tra tồn tại/số ghế/tính tiền trong transaction `readOnly`, (2) gọi `PaymentGateway.charge(...)` bên ngoài transaction DB (vẫn giữ `ReentrantLock` của suất chiếu), (3) chỉ khi `charge()` trả mã `paymentRef` thành công mới mở `@Transactional` để trừ `available_seats` và lưu `Booking` trạng thái `CONFIRMED`.
- Khi `FakePaymentGateway` ném `PaymentFailedException` (tổng tiền > 1.000.000 đồng), bước (3) không bao giờ được chạy nên `available_seats` giữ nguyên và không có bản ghi `CONFIRMED` nào được ghi xuống CSDL; khoá được giải phóng trong khối `finally` và `GlobalExceptionHandler` trả về HTTP `402 PAYMENT_FAILED`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

- `SqlQueriesTest`:
  - `i1PhimDaiDungKetQuaVaThuTu`: kiểm tra kết quả và thứ tự sắp xếp của `sql/intern/i1_phim_dai.sql`.
  - `i2SuatTheoGiaDungKetQuaVaThuTu`: kiểm tra khoảng giá biên 90.000–110.000, lọc ghế > 0 và thứ tự sắp xếp của `sql/intern/i2_suat_theo_gia.sql`.
  - `i3VeDaHuyDungKetQuaVaThuTu`: kiểm tra JOIN 4 bảng và lọc vé `CANCELLED` của `sql/intern/i3_ve_da_huy.sql`.
  - `f1PromotionsTaoBangVaKiemTraRangBuoc`: chạy `sql/fresher/f1_promotions.sql`, kiểm tra giá trị mặc định `created_at`, `movie_id` nullable và các ràng buộc `UNIQUE`, `CHECK`, `FOREIGN KEY`, độ dài `code`.
  - `f2DoanhThuTheoPhongDungSoLieu`: kiểm tra `LEFT JOIN`, đếm suất không trùng (`COUNT(DISTINCT s.id)`), tổng doanh thu chỉ tính `CONFIRMED` và không NULL.
  - `f3PhimBanChayDungSoLieu`: kiểm tra `HAVING` từ 2 lượt `CONFIRMED` trở lên và thứ tự sắp xếp.
- `CustomerAndBookingApiTest`:
  - `bookingDetailTraVeDu7TruongVa404KhiKhongTonTai`: kiểm tra `GET /api/bookings/{id}` trả đủ 7 trường và `404 NOT_FOUND`.
  - `customerTaoMoiXemDanhSachVaKiemTraLoi`: kiểm tra `POST /api/customers`, trùng email `409 CONFLICT`, validate trả `400 VALIDATION_FAILED` kèm `details`, JSON hỏng `400 BAD_REQUEST`, phân trang/sắp xếp và tham số sai.
  - `datVeThanhCongGiamGiaGoldVaHoanTacKhiThanhToanLoi`: kiểm tra `POST /api/bookings` giảm 15% cho hạng `GOLD` và hoàn tác dữ liệu với `402 PAYMENT_FAILED` khi vượt 1.000.000 đồng.
  - `datVeKiemTraDuLieuSaiThieuGheVaHuyVe`: kiểm tra `400 VALIDATION_FAILED` khi `quantity` ngoài 1..8, `404 NOT_FOUND`, `409 NOT_ENOUGH_SEATS`, huỷ vé `POST /api/bookings/{id}/cancel` và `409 INVALID_STATE` khi huỷ lại.
- `BookingConcurrencyTest`:
  - `coSoDuLieuTuChanSoGheAm`: kiểm tra ràng buộc `CHECK (available_seats >= 0)` trong `schema.sql` chặn cập nhật số ghế âm.
  - `datVeDongThoiCungLucLanThanhToanLoiKhongBanVuotGhe`: chạy đồng thời 12 luồng vào cùng 1 suất chiếu (gồm cả request vượt 1 triệu gây `402` và request hợp lệ), xác nhận bán đúng 5 vé, không vượt, không từ chối nhầm, tổng ghế khớp vé `CONFIRMED` có `payment_ref`.
  - `datVeDongThoiHaiSuatKhacNhauKhongChanNhauVaKhongBanVuot`: chạy đồng thời 12 luồng vào 2 suất chiếu khác nhau, xác nhận cả 2 suất bán đúng số ghế còn lại.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Hoàn thiện các câu truy vấn SQL tầng Intern và Fresher (`i1`–`i3`, `f1`–`f3`) | Sửa lỗi logic `WHERE` ở I1, sửa JOIN/alias ở I2–I3, dùng `LEFT JOIN` + `COUNT(DISTINCT s.id)` + `COALESCE` ở F2, thêm `CHECK`/`FK`/`UNIQUE` cho F1 | Giữ toàn bộ vì đã viết `SqlQueriesTest` chạy trực tiếp trên H2 MySQL mode để kiểm chứng từng ràng buộc và tập kết quả |
| 2 | Cài đặt `GET /api/bookings/{id}`, API khách hàng và xử lý lỗi chuẩn `ApiError` | Tạo DTO `record` riêng (`BookingDetailResponse`, `CustomerResponse`, `CreateCustomerRequest`), bổ sung `GlobalExceptionHandler` cho `400`/`404`/`409`/`402` | Giữ cấu trúc DTO và bổ sung `Sort.Order.desc("createdAt"), Sort.Order.desc("id")` để thứ tự phân trang ổn định khi hai khách tạo cùng giây; đã kiểm chứng bằng `CustomerAndBookingApiTest` |
| 3 | Thiết kế `POST /api/bookings` an toàn khi đặt vé đồng thời và hoàn tác khi thanh toán lỗi | Cân nhắc giữa giữ `PESSIMISTIC_WRITE` trong `@Transactional` suốt lúc gọi `PaymentGateway` (80 ms) hoặc giữ ghế trước rồi bù trừ, cuối cùng đề xuất `ReentrantLock` theo `showtimeId` kết hợp `UPDATE` nguyên tử có điều kiện và `CHECK (available_seats >= 0)` | Bỏ phương án giữ ghế trước khi thanh toán vì có thể làm request hợp lệ bị từ chối nhầm `409` khi request khác đang chờ `402`; giữ phương án `ReentrantLock` theo `showtimeId` + short `@Transactional` và đã kiểm chứng bằng `BookingConcurrencyTest` |
