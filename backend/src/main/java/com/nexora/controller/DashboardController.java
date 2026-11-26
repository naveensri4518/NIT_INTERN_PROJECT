package com.nexora.controller;

import com.nexora.report.DashboardService;
import com.nexora.report.DashboardService.Dashboard;
import com.nexora.security.Access;
import java.time.LocalDate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Owner dashboard: one aggregated read for every card, chart and alert. Read-only. */
@RestController
@RequestMapping("/api/dashboard")
@PreAuthorize(Access.REPORT_READERS)
public class DashboardController {

    private final DashboardService dashboard;

    public DashboardController(DashboardService dashboard) {
        this.dashboard = dashboard;
    }

    /** from and to default to the current month to today (business days in IST). */
    @GetMapping
    public Dashboard get(@RequestParam(required = false) LocalDate from,
                         @RequestParam(required = false) LocalDate to) {
        return dashboard.build(from, to);
    }
}
