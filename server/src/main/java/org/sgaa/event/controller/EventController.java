package org.sgaa.event.controller;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.event.dto.EventDto;
import org.sgaa.event.service.EventQueryService;
import org.sgaa.event.service.RegistrationService;
import org.sgaa.member.security.MemberPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/events")
@RequiredArgsConstructor
public class EventController {
    private final EventQueryService query;
    private final RegistrationService registrations;

    @GetMapping
    public ApiResponse<PageResult<EventDto.Item>> page(@AuthenticationPrincipal MemberPrincipal me,
            @RequestParam(defaultValue = "all") String filter, @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "12") @Min(1) @Max(100) long size) {
        return ApiResponse.ok(query.page(filter, me, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<EventDto.Detail> detail(@PathVariable long id, @AuthenticationPrincipal MemberPrincipal me) {
        return ApiResponse.ok(query.detail(id, me));
    }

    @PostMapping("/{id}/registration")
    @PreAuthorize("hasAuthority('MEMBER_APPROVED')")
    public ApiResponse<Void> register(@PathVariable long id, @AuthenticationPrincipal MemberPrincipal me,
            @Valid @RequestBody EventDto.Register body) {
        registrations.register(id, me.id(), body);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}/registration")
    @PreAuthorize("hasAuthority('MEMBER_APPROVED')")
    public ApiResponse<Void> cancel(@PathVariable long id, @AuthenticationPrincipal MemberPrincipal me) {
        registrations.cancel(id, me.id());
        return ApiResponse.ok();
    }
}
