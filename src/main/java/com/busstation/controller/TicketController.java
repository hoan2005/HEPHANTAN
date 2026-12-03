package com.busstation.controller;

import com.busstation.dto.request.TicketCreateRequest;
import com.busstation.dto.response.TicketResponse;
import com.busstation.service.TicketService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/tickets")
@RequiredArgsConstructor
public class TicketController {
    private final TicketService ticketService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    public TicketResponse book(@Valid @RequestBody TicketCreateRequest request) {
        return ticketService.book(request);
    }

    @PostMapping(value = "/{id}/pay", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    public TicketResponse pay(@PathVariable UUID id, @RequestParam("receipt") MultipartFile receipt) {
        return ticketService.submitPayment(id, receipt);
    }

    @GetMapping("/{id}/payment-receipt")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<byte[]> paymentReceipt(@PathVariable UUID id) {
        var receipt = ticketService.paymentReceipt(id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(receipt.contentType())).body(receipt.image());
    }

    @PostMapping("/{id}/approve-payment")
    @PreAuthorize("hasRole('ADMIN')")
    public TicketResponse approvePayment(@PathVariable UUID id) {
        return ticketService.approvePayment(id);
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public List<TicketResponse> myTickets() {
        return ticketService.myTickets();
    }

    @GetMapping("/search")
    @PreAuthorize("isAuthenticated()")
    public List<TicketResponse> search(@RequestParam(required = false) UUID tripId,
                                       @RequestParam(required = false) String status,
                                       @RequestParam(required = false) String paymentStatus) {
        return ticketService.search(tripId, status, paymentStatus);
    }
}
