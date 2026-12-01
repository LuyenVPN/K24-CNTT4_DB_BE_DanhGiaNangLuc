-- I3. Danh sách vé đã huỷ (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT b.id as booking_id, c.full_name, c.email, m.title, c.created_at
from bookings b
JOIN customers c on c.id = b.customer_id
JOIN showtimes s on s.id = b.showtime_id
JOIN moive m on m.id = b.movie_id
Where b.status = 'CANCELLED'
ORDER BY b.created_at desc;