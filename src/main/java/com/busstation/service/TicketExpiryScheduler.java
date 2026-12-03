package com.busstation.service;

import com.busstation.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@RequiredArgsConstructor
public class TicketExpiryScheduler {
    private final TicketRepository ticketRepository;
    private final TicketService ticketService;

    @Scheduled(fixedDelay = 5000)
    public void expireHolds() {
        Instant now = Instant.now();
        for (var tripId : ticketRepository.findTripsWithExpiredHolds(now)) {
            ticketService.expireUnpaidTickets(tripId, now);
        }
    }
}
