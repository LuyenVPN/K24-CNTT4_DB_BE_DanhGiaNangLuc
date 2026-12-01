package vn.rikkei.cinemabox.common;

/** Ném ra khi tham số đầu vào không hợp lệ (ngoài phạm vi, sai quy tắc truy vấn). */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
