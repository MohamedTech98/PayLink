package com.paylink.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
@Tag(name = "Reporting", description = "Administrator daily totals and revenue reports")
public class DailyTotalsController {

    private final DailyTotalsService dailyTotalsService;

    public DailyTotalsController(final DailyTotalsService dailyTotalsService) {
        this.dailyTotalsService = dailyTotalsService;
    }

    @GetMapping("/daily-totals")
    @Operation(summary = "View daily totals (payments, fees earned, commissions paid, failures per biller)")
    public DailyTotalsReport getDailyTotals(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate date,
            final HttpServletRequest request) {
        if (request == null || request.getUserPrincipal() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        if (!request.isUserInRole("ADMIN") && !request.isUserInRole("ROLE_ADMIN")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator role is required");
        }
        return dailyTotalsService.generateForDate(date);
    }
}
