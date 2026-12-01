package vn.rikkei.cinemabox.booking;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Service;
import vn.rikkei.cinemabox.payment.PaymentGateway;

/**
 * Xử lý nghiệp vụ đặt vé, xem chi tiết vé và huỷ vé.
 * Dùng khoá theo từng showtimeId để tuần tự hoá các yêu cầu trên cùng một suất chiếu
 * mà không chiếm giữ connection CSDL trong lúc gọi PaymentGateway (~80 ms).
 */
@Service
public class BookingService {

    private final BookingPersistenceService persistenceService;
    private final PaymentGateway paymentGateway;
    private final ConcurrentHashMap<Long, ReentrantLock> showtimeLocks = new ConcurrentHashMap<>();

    public BookingService(BookingPersistenceService persistenceService, PaymentGateway paymentGateway) {
        this.persistenceService = persistenceService;
        this.paymentGateway = paymentGateway;
    }

    public BookingDetailResponse getById(Long id) {
        return persistenceService.getDetailById(id);
    }

    public BookingResponse createBooking(CreateBookingRequest req) {
        ReentrantLock lock = lockForShowtime(req.showtimeId());
        lock.lock();
        try {
            long totalAmount = persistenceService.prepareAndComputeTotal(
                    req.customerId(), req.showtimeId(), req.quantity());

            String paymentRef = paymentGateway.charge(req.customerId(), totalAmount);

            return persistenceService.confirmBooking(
                    req.customerId(), req.showtimeId(), req.quantity(), totalAmount, paymentRef);
        } finally {
            lock.unlock();
        }
    }

    public BookingResponse cancelBooking(Long id) {
        Long showtimeId = persistenceService.findShowtimeIdByBookingId(id);
        ReentrantLock lock = lockForShowtime(showtimeId);
        lock.lock();
        try {
            return persistenceService.cancelBooking(id);
        } finally {
            lock.unlock();
        }
    }

    private ReentrantLock lockForShowtime(Long showtimeId) {
        return showtimeLocks.computeIfAbsent(showtimeId, id -> new ReentrantLock(true));
    }
}
