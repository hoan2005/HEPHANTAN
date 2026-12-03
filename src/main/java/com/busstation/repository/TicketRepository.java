package com.busstation.repository;

import com.busstation.entity.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketRepository extends JpaRepository<Ticket, UUID> {
    @Query("""
            select distinct t.seatNumber from Ticket t
            where t.trip.id = :tripId and t.status <> 'CANCELLED'
              and (t.paymentStatus <> 'UNPAID' or t.paymentExpiresAt is null or t.paymentExpiresAt > :now)
            order by t.seatNumber
            """)
    List<Integer> findOccupiedSeats(UUID tripId, Instant now);

    boolean existsByTripId(UUID tripId);
    boolean existsByTripIdAndSeatNumberAndStatusNot(UUID tripId, Integer seatNumber, String status);
    long countByTripIdAndStatusNot(UUID tripId, String status);
    boolean existsByTripIdAndSeatNumberGreaterThanAndStatusNot(UUID tripId, Integer seatNumber, String status);

    @Query("select t.trip.id from Ticket t where t.id = :id")
    Optional<UUID> findTripId(UUID id);

    @Query("""
            select distinct t.trip.id from Ticket t where t.status = 'HELD'
              and t.paymentStatus = 'UNPAID' and t.paymentExpiresAt <= :now
            """)
    List<UUID> findTripsWithExpiredHolds(Instant now);

    @Modifying
    @Query("""
            update Ticket t set t.status = 'CANCELLED', t.paymentStatus = 'EXPIRED', t.updatedAt = :updatedAt
            where t.trip.id = :tripId and t.status = 'HELD'
              and t.paymentStatus = 'UNPAID' and t.paymentExpiresAt <= :now
            """)
    int expireHolds(UUID tripId, Instant now, LocalDateTime updatedAt);
    boolean existsByTicketCode(String ticketCode);
    Optional<Ticket> findByTicketCode(String ticketCode);
    List<Ticket> findByTripId(UUID tripId);
    List<Ticket> findByUserId(UUID userId);
}
