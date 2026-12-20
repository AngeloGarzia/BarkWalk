package com.barkwalk.booking.repository;

import com.barkwalk.booking.domain.Booking;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
// Comptages et existence de réservations actives par balade ou utilisateur.

public interface BookingRepository extends JpaRepository<Booking, Long> {
    long countByWalkIdAndStatusIn(Long walkId, Collection<String> statuses);

    List<Booking> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<Booking> findByWalkId(Long walkId);

    List<Booking> findByDogId(Long dogId);

    boolean existsByWalkIdAndDogIdAndStatusNotIn(Long walkId, Long dogId, Collection<String> statuses);

    boolean existsByUserIdAndTrialTrue(Long userId);

    long countByUserIdAndStatus(Long userId, String status);

    List<Booking> findByStatusAndPaymentExpiresAtBefore(String status, Instant before);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") Long id);
}
