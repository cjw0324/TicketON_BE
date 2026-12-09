package org.codeNbug.mainserver.domain.admin.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeNbug.mainserver.domain.admin.dto.request.RoleUpdateRequest;
import org.codeNbug.mainserver.domain.admin.dto.response.DashboardStatsResponse;
import org.codeNbug.mainserver.domain.admin.dto.response.EventAdminDto;
import org.codeNbug.mainserver.domain.admin.dto.response.ModifyRoleResponse;
import org.codeNbug.mainserver.domain.admin.service.AdminService;
import org.codeNbug.mainserver.domain.event.entity.EventStatusEnum;
import org.codeNbug.mainserver.global.dto.RsData;
import org.codenbug.common.util.CookieUtil;
import org.springframework.beans.factory.annotation.Value;
import org.codenbug.user.domain.user.constant.UserRole;
import org.codenbug.user.security.annotation.RoleRequired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.HashMap;

/**
 * 관리자 컨트롤러
 */
@Controller
@RequestMapping("/admin")
@RequiredArgsConstructor
@Slf4j
public class AdminController {

    private final AdminService adminService;
    private final CookieUtil cookieUtil;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    /** /admin 으로 들어오면 대시보드로 보낸다 (매핑이 없어 로그인 상태에서 404가 나던 문제) */
    @GetMapping({"", "/"})
    public String index() {
        return "redirect:/admin/dashboard";
    }

    /**
     * 관리자 대시보드 페이지
     */
    @RoleRequired(UserRole.ADMIN)
    @GetMapping("/dashboard")
    public String dashboard(HttpServletRequest request, Model model) {
        // 인증 정보 확인 로직 (필요 시 구현)
        log.info(">> 관리자 대시보드 페이지 요청");

        // 대시보드 통계 정보 조회
        try {
            DashboardStatsResponse stats = adminService.getDashboardStats();
            model.addAttribute("stats", stats);
            log.info(">> 대시보드 통계 정보 조회 성공: 사용자={}, 이벤트={}",
                    stats.getTotalUsers(), stats.getTotalEvents());
        } catch (Exception e) {
            log.error(">> 대시보드 통계 정보 조회 실패: {}", e.getMessage(), e);
            model.addAttribute("errorMessage", "통계 정보를 불러오는 데 실패했습니다.");
        }

        model.addAttribute("welcomeMessage", "관리자 대시보드에 오신 것을 환영합니다!");
        return "admin/dashboard";
    }

    /**
     * 관리자 로그인 안내. 관리자도 서비스와 같은 구글 로그인을 쓰고, 권한(ROLE_ADMIN)은 DB의 role로 판단한다.
     */
    @GetMapping("/login")
    public String loginPage(Model model) {
        model.addAttribute("frontendUrl", frontendUrl);
        return "admin/login";
    }

    @GetMapping("/logout")
    public String logout(HttpServletResponse response) {
        cookieUtil.clearAccessToken(response);
        return "redirect:/admin/login";
    }

    /**
     * 사용자 관리 페이지
     */
    @RoleRequired(UserRole.ADMIN)
    @GetMapping("/users")
    public String userManagement(Model model) {
        model.addAttribute("users", adminService.getAllUsers());
        model.addAttribute("roles", UserRole.values());
        return "admin/users";
    }

    /**
     * 사용자 역할 변경
     */
    @RoleRequired(UserRole.ADMIN)
    @PutMapping("/api/users/{userId}/role")
    @ResponseBody
    public ResponseEntity<RsData<ModifyRoleResponse>> modifyRole(
            @PathVariable Long userId,
            @Valid @RequestBody RoleUpdateRequest request) {
        ModifyRoleResponse response = adminService.modifyRole(userId, request.getRole());
        return ResponseEntity.ok(new RsData<>("200-SUCCESS", "권한 변경 성공", response));
    }

    /**
     * 티켓 관리 페이지
     */
    @RoleRequired(UserRole.ADMIN)
    @GetMapping("/tickets")
    public String ticketManagement(Model model) {
        log.info(">> 티켓 관리 페이지 요청");

        try {
            // 모든 티켓 목록 조회
            List<org.codeNbug.mainserver.domain.admin.dto.response.TicketAdminDto> tickets = adminService.getAllTickets();
            model.addAttribute("tickets", tickets);

            log.info(">> 티켓 목록 조회 성공: {} 개의 티켓", tickets.size());
        } catch (Exception e) {
            log.error(">> 티켓 목록 조회 실패: {}", e.getMessage(), e);
            model.addAttribute("errorMessage", "티켓 목록을 불러오는 데 실패했습니다.");
        }

        return "admin/tickets";
    }

    /**
     * 이벤트 관리 페이지
     */
    @RoleRequired(UserRole.ADMIN)
    @GetMapping("/events")
    public String eventManagement(Model model) {
        log.info(">> 이벤트 관리 페이지 요청");

        try {
            // 모든 이벤트 목록 조회
            List<org.codeNbug.mainserver.domain.admin.dto.response.EventAdminDto> events = adminService.getAllEvents();
            model.addAttribute("events", events);

            log.info(">> 이벤트 목록 조회 성공: {} 개의 이벤트", events.size());
        } catch (Exception e) {
            log.error(">> 이벤트 목록 조회 실패: {}", e.getMessage(), e);
            model.addAttribute("errorMessage", "이벤트 목록을 불러오는 데 실패했습니다.");
        }

        return "admin/events";
    }

    // 페이지 요청은 로그인 안내로, API 요청은 JSON 오류로 응답한다
    @ExceptionHandler(Exception.class)
    public Object handleException(Exception e, RedirectAttributes redirectAttributes, HttpServletRequest request) {
        log.error(">> 관리자 요청 처리 중 예외: {}", e.getMessage(), e);
        if (request.getRequestURI().contains("/api/")) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(RsData.error("500-INTERNAL_SERVER_ERROR", "요청 처리 중 오류가 발생했습니다: " + e.getMessage()));
        }
        redirectAttributes.addFlashAttribute("errorMessage", "요청 처리 중 오류가 발생했습니다: " + e.getMessage());
        return "redirect:/admin/login";
    }

    /**
     * 이벤트 상세 정보 페이지
     */
    @RoleRequired(UserRole.ADMIN)
    @GetMapping("/events/{id}")
    public String eventDetail(@PathVariable("id") Long eventId, Model model, RedirectAttributes redirectAttributes) {
        log.info(">> 이벤트 상세 정보 페이지 요청: id={}", eventId);

        try {
            // 특정 이벤트 조회
            org.codeNbug.mainserver.domain.admin.dto.response.EventAdminDto event = adminService.getEvent(eventId);
            model.addAttribute("event", event);

            // 해당 이벤트의 티켓 목록 조회 (옵션)
            List<org.codeNbug.mainserver.domain.admin.dto.response.TicketAdminDto> tickets =
                    adminService.getAllTickets().stream()
                            .filter(ticket -> ticket.getEventId().equals(eventId))
                            .collect(Collectors.toList());
            model.addAttribute("tickets", tickets);

            log.info(">> 이벤트 상세 정보 조회 성공: id={}, 티켓 수={}", eventId, tickets.size());

            return "admin/event-detail";
        } catch (Exception e) {
            log.error(">> 이벤트 상세 정보 조회 실패: {}", e.getMessage(), e);
            redirectAttributes.addFlashAttribute("errorMessage", "이벤트 상세 정보를 불러오는 데 실패했습니다: " + e.getMessage());
            return "redirect:/admin/events";
        }
    }

    /**
     * 이벤트를 삭제합니다.
     * 관리자 권한으로 이벤트를 삭제하고, 관련된 구매자들에게 알림을 전송합니다.
     *
     * @param eventId 삭제할 이벤트 ID
     * @return 성공 메시지
     * @throws IllegalAccessException 이미 삭제된 이벤트인 경우
     */
    @DeleteMapping("/events/{eventId}")
    public ResponseEntity<RsData<String>> deleteEvent(@PathVariable Long eventId) throws IllegalAccessException {
        log.info(">> 이벤트 삭제 요청: eventId={}", eventId);
        adminService.deleteEvent(eventId);
        log.info(">> 이벤트 삭제 완료: eventId={}", eventId);
        return ResponseEntity.ok(RsData.success("이벤트가 성공적으로 삭제되었습니다."));
    }

    /**
     * 삭제 대기 중인 이벤트 목록을 조회합니다.
     */
    @GetMapping("/api/events/deleted")
    @RoleRequired(UserRole.ADMIN)
    public ResponseEntity<RsData<List<EventAdminDto>>> getDeletedEvents() {
        log.info(">> 삭제 대기 중인 이벤트 목록 조회 요청");
        
        try {
            List<EventAdminDto> events = adminService.getDeletedEvents();
            log.info(">> 삭제 대기 중인 이벤트 목록 조회 성공: {} 개의 이벤트", events.size());
            return ResponseEntity.ok(RsData.success("삭제 대기 중인 이벤트 목록 조회 성공", events));
        } catch (Exception e) {
            log.error(">> 삭제 대기 중인 이벤트 목록 조회 실패: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(RsData.error("500-INTERNAL_SERVER_ERROR", "삭제 대기 중인 이벤트 목록을 불러오는 데 실패했습니다."));
        }
    }

    /**
     * 삭제된 이벤트를 복구합니다.
     * 
     * @param eventId 복구할 이벤트 ID
     * @return 복구된 이벤트 정보
     */
    @PostMapping("/api/events/{eventId}/restore")
    @RoleRequired(UserRole.ADMIN)
    public ResponseEntity<RsData<EventAdminDto>> restoreEvent(
            @PathVariable Long eventId) {
        log.info(">> 이벤트 복구 요청: eventId={}", eventId);
        
        try {
            EventAdminDto event = adminService.restoreEvent(eventId);
            log.info(">> 이벤트 복구 성공: eventId={}", eventId);
            return ResponseEntity.ok(RsData.success("이벤트가 성공적으로 복구되었습니다.", event));
        } catch (IllegalAccessException e) {
            log.error(">> 이벤트 복구 실패: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(RsData.error("400-BAD_REQUEST", e.getMessage()));
        } catch (Exception e) {
            log.error(">> 이벤트 복구 중 오류 발생: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(RsData.error("500-INTERNAL_SERVER_ERROR", "이벤트 복구 중 오류가 발생했습니다."));
        }
    }

    /**
     * 이벤트 목록을 JSON으로 반환하는 API
     */
    @GetMapping(value = "/api/events", produces = "application/json")
    @ResponseBody
    public Map<String, Object> getEventListJson() {
        List<EventAdminDto> events = adminService.getAllEvents();
        Map<String, Object> result = new HashMap<>();
        result.put("events", events);
        return result;
    }

    /**
     * 모니터링(Grafana) 페이지
     */
    @GetMapping("/monitoring")
    @RoleRequired(UserRole.ADMIN)
    public String monitoringPage(Model model) {
        model.addAttribute("currentPage", "monitoring");
        return "admin/monitoring";
    }
}