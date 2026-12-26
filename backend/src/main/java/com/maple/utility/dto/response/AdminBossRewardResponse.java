package com.maple.utility.dto.response;

import java.time.LocalDate;
import java.util.List;
import com.maple.utility.entity.BossItemKind;
import com.maple.utility.entity.Difficulty;

public final class AdminBossRewardResponse {
	private AdminBossRewardResponse() { }

	public record Character(Long id, String characterName) { }
	public record Row(Long id, String version, Long characterId, String characterName, Long bossId,
			String bossName, Difficulty difficulty, LocalDate periodStart, LocalDate periodEnd, Long dropItemId,
			String itemName, String detailItem, int quantity, BossItemKind itemKind, Long mesoAmount,
			int partySize, int maxPartySize, long crystalPrice, String periodVersion) { }
	public record Group(Long bossId, String bossName, Difficulty difficulty, LocalDate periodStart,
			LocalDate periodEnd, int partySize, int maxPartySize, long crystalPrice, String periodVersion, List<Item> items) { }
	public record Item(Long id, String itemName, BossItemKind itemKind, int defaultQuantity,
			List<String> detailOptions, boolean acquired) { }
	public record ColumnLabels(List<String> bossNames, List<String> rewardLabels) { }
}
