package com.maple.utility.dto.request;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AdminBossRewardBatchRequest(
		@NotNull @Size(max = 500) List<@NotNull @Valid Change> changes,
		@NotNull @Size(max = 500) List<@NotNull @Valid PartySize> partySizes
) {
	public record Change(Long id, String version, String originalPeriodVersion, @Valid Target target) { }
	public record Target(
			@NotNull Long characterId, @NotNull Long bossId, @NotNull LocalDate periodStart,
			String periodVersion, @NotNull Long dropItemId, @Min(1) int quantity, @Size(max = 100) String detailItem
	) { }
	public record PartySize(
			@NotNull Long characterId, @NotNull Long bossId, @NotNull LocalDate periodStart,
			String periodVersion, @Min(1) int partySize
	) { }
}
