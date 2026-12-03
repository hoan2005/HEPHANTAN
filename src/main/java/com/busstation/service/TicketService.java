package com.busstation.service;

import com.busstation.dto.request.TicketCreateRequest;
import com.busstation.dto.response.TicketResponse;
import com.busstation.entity.Ticket;
import com.busstation.entity.Trip;
import com.busstation.entity.User;
import com.busstation.entity.UserRole;
import com.busstation.entity.UserStatus;
import com.busstation.exception.BusinessException;
import com.busstation.repository.TicketRepository;
import com.busstation.repository.TripRepository;
import com.busstation.repository.UserRepository;
import com.busstation.security.UserPrincipal;
import com.busstation.util.CodeGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TicketService {
    private final TicketRepository ticketRepository;
    private final TripRepository tripRepository;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbc;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TicketResponse book(TicketCreateRequest request) {
        Trip trip = tripRepository.findLockedById(request.getTripId())
                .orElseThrow(() -> BusinessException.notFound("Không tìm thấy chuyến xe"));
        if (!trip.isOpenForBooking()) {
            throw BusinessException.conflict("Chuyến xe không còn nhận đặt vé");
        }
        if (request.getSeatNumber() < 1 || request.getSeatNumber() > trip.getTotalSeats()) {
            throw BusinessException.badRequest("Số ghế nằm ngoài sơ đồ ghế của chuyến");
        }
        expireHolds(trip, Instant.now());
        if (ticketRepository.existsByTripIdAndSeatNumberAndStatusNot(trip.getId(), request.getSeatNumber(), "CANCELLED")) {
            throw BusinessException.conflict("Ghế đã được đặt");
        }
        int remaining = availableSeats(trip);
        if (remaining <= 0) {
            throw BusinessException.badRequest("Chuyến xe đã hết chỗ");
        }
        UserPrincipal principal = currentUser();
        UUID bookerId = request.getCustomerId() == null ? principal.getId() : request.getCustomerId();
        if (!bookerId.equals(principal.getId()) && !canManageTickets(principal)) {
            throw BusinessException.forbidden("Không có quyền đặt vé cho người khác");
        }
        User user = userRepository.findById(bookerId)
                .orElseThrow(() -> BusinessException.notFound("Không tìm thấy người dùng"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw BusinessException.badRequest("Tài khoản đặt vé không hoạt động");
        }
        String ticketCode = CodeGenerator.generate("TKT", ticketRepository.count());
        Ticket ticket = Ticket.builder()
                .trip(trip)
                .user(user)
                .ticketCode(ticketCode)
                .seatNumber(request.getSeatNumber())
                .price(trip.getBasePrice())
                .status("HELD")
                .paymentStatus("UNPAID")
                .paymentExpiresAt(Instant.now().plus(5, ChronoUnit.MINUTES))
                .build();
        trip.setAvailableSeats(remaining - 1);
        return toResponse(ticketRepository.save(ticket));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TicketResponse submitPayment(UUID id, MultipartFile file) {
        Receipt receipt = readImage(file);
        Ticket ticket = lockTripAndFindTicket(id);
        if (!ticket.getUser().getId().equals(currentUserId())) {
            throw BusinessException.forbidden("Không có quyền thanh toán vé này");
        }
        if ("REVIEW_PENDING".equals(ticket.getPaymentStatus())) {
            return toResponse(ticket);
        }
        if (!"HELD".equals(ticket.getStatus()) || !"UNPAID".equals(ticket.getPaymentStatus())
                || !ticket.getPaymentExpiresAt().isAfter(Instant.now())
                || !ticket.getTrip().isOpenForBooking()) {
            throw BusinessException.conflict("Vé đã hết thời gian giữ ghế hoặc chuyến đã ngừng nhận thanh toán");
        }
        jdbc.update("insert into ticket_payment_receipts (ticket_id, content_type, image) values (?, ?, ?)",
                id.toString(), receipt.contentType(), receipt.image());
        ticket.setPaymentStatus("REVIEW_PENDING");
        return toResponse(ticket);
    }

    @Transactional(readOnly = true)
    public Receipt paymentReceipt(UUID id) {
        requireAdmin();
        return jdbc.query("select content_type, image from ticket_payment_receipts where ticket_id = ?",
                rs -> {
                    if (!rs.next()) {
                        throw BusinessException.notFound("Chưa có ảnh chuyển khoản");
                    }
                    return new Receipt(rs.getString("content_type"), rs.getBytes("image"));
                }, id.toString());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TicketResponse approvePayment(UUID id) {
        requireAdmin();
        Ticket ticket = lockTripAndFindTicket(id);
        if ("PAID".equals(ticket.getPaymentStatus())) {
            return toResponse(ticket);
        }
        if (!"HELD".equals(ticket.getStatus()) || !"REVIEW_PENDING".equals(ticket.getPaymentStatus())) {
            throw BusinessException.conflict("Vé chưa có ảnh chuyển khoản để xác nhận");
        }
        ticket.setPaymentStatus("PAID");
        ticket.setStatus("CONFIRMED");
        return toResponse(ticket);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void expireUnpaidTickets(UUID tripId, Instant now) {
        tripRepository.findLockedById(tripId).ifPresent(trip -> expireHolds(trip, now));
    }

    private void expireHolds(Trip trip, Instant now) {
        if (ticketRepository.expireHolds(trip.getId(), now, LocalDateTime.now()) > 0) {
            trip.setAvailableSeats(availableSeats(trip));
        }
    }

    private int availableSeats(Trip trip) {
        return trip.getTotalSeats() - Math.toIntExact(
                ticketRepository.countByTripIdAndStatusNot(trip.getId(), "CANCELLED"));
    }

    private Ticket lockTripAndFindTicket(UUID id) {
        UUID tripId = ticketRepository.findTripId(id)
                .orElseThrow(() -> BusinessException.notFound("Không tìm thấy vé"));
        tripRepository.findLockedById(tripId)
                .orElseThrow(() -> BusinessException.notFound("Không tìm thấy chuyến xe"));
        return ticketRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("Không tìm thấy vé"));
    }

    private void requireAdmin() {
        if (currentUser().getRole() != UserRole.ADMIN) {
            throw BusinessException.forbidden("Chỉ quản trị viên được duyệt thanh toán");
        }
    }

    private Receipt readImage(MultipartFile file) {
        if (file.isEmpty() || file.getSize() > 5 * 1024 * 1024) {
            throw BusinessException.badRequest("Ảnh chuyển khoản phải có dung lượng tối đa 5 MB");
        }
        try {
            byte[] bytes = file.getBytes();
            try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(input);
                if (readers.hasNext()) {
                    var reader = readers.next();
                    try {
                        reader.setInput(input, true, true);
                        String contentType = switch (reader.getFormatName()) {
                            case "JPEG", "jpeg" -> "image/jpeg";
                            case "PNG", "png" -> "image/png";
                            default -> null;
                        };
                        if (contentType != null && (long) reader.getWidth(0) * reader.getHeight(0) <= 16_000_000) {
                            reader.read(0);
                            return new Receipt(contentType, bytes);
                        }
                    } finally {
                        reader.dispose();
                    }
                }
            }
        } catch (IOException | IllegalArgumentException ex) {
            throw BusinessException.badRequest("Không đọc được ảnh chuyển khoản");
        }
        throw BusinessException.badRequest("Chọn ảnh PNG hoặc JPEG có tối đa 16 triệu điểm ảnh");
    }

    @Transactional(readOnly = true)
    public List<TicketResponse> search(UUID tripId, String status, String paymentStatus) {
        UserPrincipal principal = currentUser();
        List<Ticket> tickets = canManageTickets(principal)
                ? ticketRepository.findAll() : ticketRepository.findByUserId(principal.getId());
        return tickets.stream()
                .filter(t -> tripId == null || t.getTrip().getId().equals(tripId))
                .filter(t -> status == null || status.isBlank() || t.getStatus().equalsIgnoreCase(status))
                .filter(t -> paymentStatus == null || paymentStatus.isBlank() || t.getPaymentStatus().equalsIgnoreCase(paymentStatus))
                .map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<TicketResponse> myTickets() {
        return ticketRepository.findByUserId(currentUserId()).stream().map(this::toResponse).toList();
    }

    private UUID currentUserId() {
        return currentUser().getId();
    }

    private UserPrincipal currentUser() {
        return (UserPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    private boolean canManageTickets(UserPrincipal principal) {
        return principal.getRole() == UserRole.ADMIN || principal.getRole() == UserRole.EMPLOYEE;
    }

    private TicketResponse toResponse(Ticket t) {
        return TicketResponse.builder()
                .id(t.getId())
                .ticketCode(t.getTicketCode())
                .tripId(t.getTrip().getId())
                .userId(t.getUser().getId())
                .seatNumber(t.getSeatNumber())
                .price(t.getPrice())
                .status(t.getStatus())
                .paymentStatus(t.getPaymentStatus())
                .paymentExpiresAt(t.getPaymentExpiresAt())
                .build();
    }

    public record Receipt(String contentType, byte[] image) {}
}
