-- I2. Suất chiếu giá từ 90.000 đến 110.000 còn ghế (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT m.title, r.name As room_name, s.start_time, s.price, s.available_seats
FROM showtimes
JOIN movies m on m.id = s.moive_id
JOIN rooms r on r.id = s.room_id
Where s.price >= 90000 AND s.price <=110000 And a.available_seats <=1
order by r.price desc, s.start_time asc;