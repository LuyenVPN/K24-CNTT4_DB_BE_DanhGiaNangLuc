package vn.rikkei.cinemabox.showtime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShowtimeRepository extends JpaRepository<Showtime, Long> {

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Showtime s SET s.availableSeats = s.availableSeats - :qty WHERE s.id = :id AND s.availableSeats >= :qty")
    int decrementAvailableSeats(@Param("id") Long id, @Param("qty") int qty);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Showtime s SET s.availableSeats = s.availableSeats + :qty WHERE s.id = :id")
    int incrementAvailableSeats(@Param("id") Long id, @Param("qty") int qty);
}
