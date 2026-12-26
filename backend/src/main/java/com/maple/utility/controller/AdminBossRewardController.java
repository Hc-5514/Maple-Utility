package com.maple.utility.controller;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.maple.utility.dto.request.AdminBossRewardBatchRequest;
import com.maple.utility.dto.response.AdminBossRewardResponse;
import com.maple.utility.dto.response.PageResponse;
import com.maple.utility.entity.ResetPeriod;
import com.maple.utility.security.JwtAuthentication;
import com.maple.utility.service.AdminBossRewardService;

@RestController
@RequestMapping("/api/v1/admin/boss-rewards")
public class AdminBossRewardController {
	private final AdminBossRewardService service;

	public AdminBossRewardController(AdminBossRewardService service) { this.service = service; }

	@GetMapping
	public PageResponse<AdminBossRewardResponse.Row> list(Authentication authentication,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
		return service.list(principal(authentication), page, size);
	}

	@GetMapping("/characters")
	public List<AdminBossRewardResponse.Character> characters(Authentication authentication) {
		return service.characters(principal(authentication));
	}

	@GetMapping("/options")
	public List<AdminBossRewardResponse.Group> options(Authentication authentication, @RequestParam Long characterId,
			@RequestParam LocalDate periodStart, @RequestParam ResetPeriod resetPeriod) {
		return service.options(principal(authentication), characterId, periodStart, resetPeriod);
	}

	@PostMapping("/batch")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void save(Authentication authentication, @Valid @RequestBody AdminBossRewardBatchRequest request) {
		service.save(principal(authentication), request);
	}

	private JwtAuthentication principal(Authentication authentication) {
		return (JwtAuthentication) authentication.getPrincipal();
	}
}
