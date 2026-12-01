-- I1. Phim chính kịch, hài dài từ 100 phút (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
Select m.title, m.genre, m.duration_min
From movies m
Where m.genre = 'DRAMA' Or 'COMEDY' And m.duration_min >= 100
Order By m.duration_min DESC, m.title ASC;