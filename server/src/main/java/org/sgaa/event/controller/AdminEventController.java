package org.sgaa.event.controller;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.event.dto.EventDto;
import org.sgaa.event.service.AdminEventService;
import org.sgaa.event.service.EventQueryService;
import org.sgaa.event.service.RegistrationService;
import org.sgaa.site.dto.AdminCategoryDto;
import org.sgaa.site.rule.CategoryRules;
import org.sgaa.site.service.AdminCategoryService;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/admin/events")
@RequiredArgsConstructor
public class AdminEventController {
    private final EventQueryService query;
    private final AdminEventService events;
    private final AdminCategoryService categories;
    private final RegistrationService registrations;

    @GetMapping
    @PreAuthorize("hasAuthority('event:view')")
    public ApiResponse<PageResult<EventDto.Item>> page(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status, @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) long size) {
        return ApiResponse.ok(query.adminPage(keyword, status, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('event:view')")
    public ApiResponse<EventDto.Detail> detail(@PathVariable long id) {
        return ApiResponse.ok(query.adminDetail(id));
    }

    @GetMapping("/categories")
    @PreAuthorize("hasAuthority('event:view')")
    public ApiResponse<List<AdminCategoryDto.Item>> categories() {
        return ApiResponse.ok(categories.list(CategoryRules.SCOPE_EVENT, null, null));
    }

    @GetMapping("/options")
    @PreAuthorize("hasAuthority('event:edit')")
    public ApiResponse<EventDto.Options> options(@RequestParam(defaultValue = "") String keyword) {
        return ApiResponse.ok(query.options(keyword));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('event:edit')")
    public ApiResponse<Long> create(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody EventDto.Save body, HttpServletRequest request) {
        return ApiResponse.ok(events.save(me.id(), null, body, ClientInfo.of(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('event:edit')")
    public ApiResponse<Long> update(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            @Valid @RequestBody EventDto.Save body, HttpServletRequest request) {
        return ApiResponse.ok(events.save(me.id(), id, body, ClientInfo.of(request)));
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAuthority('event:publish')")
    public ApiResponse<Void> status(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            @Valid @RequestBody EventDto.Status body, HttpServletRequest request) {
        events.status(me.id(), id, body.status(), ClientInfo.of(request));
        return ApiResponse.ok();
    }

    @GetMapping("/{id}/registrations")
    @PreAuthorize("hasAuthority('event:registration')")
    public ApiResponse<List<EventDto.Row>> roster(@PathVariable long id) {
        return ApiResponse.ok(registrations.roster(id));
    }

    @PutMapping("/{id}/registrations/{registrationId}/check-in")
    @PreAuthorize("hasAuthority('event:registration')")
    public ApiResponse<Void> checkIn(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            @PathVariable long registrationId, @Valid @RequestBody EventDto.CheckIn body, HttpServletRequest request) {
        registrations.checkIn(me.id(), id, registrationId, body.checkedIn(), ClientInfo.of(request));
        return ApiResponse.ok();
    }

    @GetMapping("/{id}/export")
    @PreAuthorize("hasAuthority('event:export')")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            HttpServletRequest request) {
        String csv = registrations.export(me.id(), id, ClientInfo.of(request));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_TYPE, "text/csv;charset=UTF-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=event-" + id + ".csv")
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }
}
