package com.maple.utility.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.maple.utility.dto.response.AdminBossRewardResponse.ColumnLabels;
import com.maple.utility.service.AdminBossRewardService;

@RestController
public class BossAcquisitionColumnController {
	private final AdminBossRewardService service;

	public BossAcquisitionColumnController(AdminBossRewardService service) { this.service = service; }

	@GetMapping("/api/v1/boss/acquisition-column-labels")
	public ColumnLabels labels() { return service.columnLabels(); }
}
