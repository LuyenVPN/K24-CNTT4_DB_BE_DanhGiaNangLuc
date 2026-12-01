package vn.rikkei.cinemabox.booking;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.common.InvalidStateException;
import vn.rikkei.cinemabox.common.NotEnoughSeatsException;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

/**
 * Tác vụ CSDL ngắn cho đặt vé và huỷ vé.
 * Tách riêng khỏi bước gọi PaymentGateway để không giữ kết nối CSDL khi chờ cổng thanh toán (80 ms).
 */
@Service
public class BookingPersistenceService {

    private static final String GOLD_LEVEL = "GOLD";
    private static final String STATUS_CONFIRMED = "CONFIRMED";
    private static final String STATUS_CANCELLED = "CANCELLED";

    private final BookingRepository bookingRepository;
    private final CustomerRepository customerRepository;
    private final ShowtimeRepository showtimeRepository;

    public BookingPersistenceService(BookingRepository bookingRepository,
                                     CustomerRepository customerRepository,
                                     ShowtimeRepository showtimeRepository) {
        this.bookingRepository = bookingRepository;
        this.customerRepository = customerRepository;
        this.showtimeRepository = showtimeRepository;
    }

    @Transactional(readOnly = true)
    public BookingDetailResponse getDetailById(Long id) {
        Booking booking = bookingRepository.findDetailById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + id));
        return BookingDetailResponse.from(booking);
    }

    @Transactional(readOnly = true)
    public long prepareAndComputeTotal(Long customerId, Long showtimeId, int quantity) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khách hàng id=" + customerId));
        Showtime showtime = showtimeRepository.findById(showtimeId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy suất chiếu id=" + showtimeId));

        if (showtime.getAvailableSeats() < quantity) {
            throw new NotEnoughSeatsException(
                    "Suất chiếu id=" + showtimeId + " chỉ còn " + showtime.getAvailableSeats() + " ghế");
        }

        long baseAmount = showtime.getPrice() * (long) quantity;
        if (GOLD_LEVEL.equalsIgnoreCase(customer.getMemberLevel())) {
            return (baseAmount * 85L) / 100L;
        }
        return baseAmount;
    }

    @Transactional
    public BookingResponse confirmBooking(Long customerId, Long showtimeId, int quantity,
                                          long totalAmount, String paymentRef) {
        int updated = showtimeRepository.decrementAvailableSeats(showtimeId, quantity);
        if (updated == 0) {
            throw new NotEnoughSeatsException("Suất chiếu id=" + showtimeId + " không còn đủ ghế");
        }

        Booking booking = new Booking();
        booking.setCustomer(customerRepository.getReferenceById(customerId));
        booking.setShowtime(showtimeRepository.getReferenceById(showtimeId));
        booking.setQuantity(quantity);
        booking.setTotalAmount(totalAmount);
        booking.setStatus(STATUS_CONFIRMED);
        booking.setPaymentRef(paymentRef);

        Booking saved = bookingRepository.save(booking);
        return BookingResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public Long findShowtimeIdByBookingId(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + bookingId));
        return booking.getShowtime().getId();
    }

    @Transactional
    public BookingResponse cancelBooking(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + bookingId));

        if (!STATUS_CONFIRMED.equals(booking.getStatus())) {
            throw new InvalidStateException(
                    "Không thể huỷ vé id=" + bookingId + " vì đang ở trạng thái " + booking.getStatus());
        }

        booking.setStatus(STATUS_CANCELLED);
        showtimeRepository.incrementAvailableSeats(booking.getShowtime().getId(), booking.getQuantity());
        Booking saved = bookingRepository.save(booking);
        return BookingResponse.from(saved);
    }
}
