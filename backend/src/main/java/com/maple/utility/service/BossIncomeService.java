package com.maple.utility.service;

import java.time.LocalDate;

import org.springframework.stereotype.Service;

import com.maple.utility.entity.BossItemKind;
import com.maple.utility.entity.BossMaster;
import com.maple.utility.entity.BossPeriodEntry;
import com.maple.utility.entity.ResetPeriod;
import com.maple.utility.repository.BossDropItemRepository;
import com.maple.utility.repository.BossItemAcquisitionRepository;
import com.maple.utility.repository.BossPeriodEntryRepository;

/** 전환 이후 카드·모달·통계에 공통 적용하는 결정 및 메소 주머니 수익. */
@Service
public class BossIncomeService {
	public static final long POUCH_UNIT_MESO = 10_000_000L;

	private final BossPeriodEntryRepository entries;
	private final BossDropItemRepository drops;
	private final BossItemAcquisitionRepository acquisitions;

	public BossIncomeService(BossPeriodEntryRepository entries, BossDropItemRepository drops,
			BossItemAcquisitionRepository acquisitions) {
		this.entries = entries;
		this.drops = drops;
		this.acquisitions = acquisitions;
	}

	public int defaultPartySize(Long characterId, BossMaster boss, LocalDate start) {
		if (boss.getResetPeriod() != ResetPeriod.WEEKLY || boss.getMaxPartySize() == 1) {
			return 1;
		}
		return entries.findByCharacter_IdAndBoss_IdAndPeriodStart(characterId, boss.getId(), start.minusWeeks(1))
				.map(entry -> Math.min(boss.getMaxPartySize(), entry.getPartySize())).orElse(1);
	}

	public long income(Long characterId, BossMaster boss, LocalDate start, BossPeriodEntry entry, boolean completed) {
		if (!completed) {
			return 0L;
		}
		if (entry == null) {
			long pouchIncome = boss.getSeasonNumber() == null ? 0L : drops.findByBossIdAndActiveTrueOrderByIdAsc(boss.getId()).stream()
					.filter(item -> item.getItemKind() == BossItemKind.MESO_POUCH)
					.mapToLong(item -> item.getDefaultQuantity() * POUCH_UNIT_MESO).sum();
			return pouchIncome + boss.getCrystalPrice() / defaultPartySize(characterId, boss, start);
		}
		return acquisitions.findByPeriodEntry_IdOrderByIdAsc(entry.getId()).stream()
				.collect(java.util.stream.Collectors.toMap(a -> a.getBossDropItem().getId(), a -> a, (first, second) -> first))
				.values().stream().mapToLong(a -> switch (a.getBossDropItem().getItemKind()) {
					case CRYSTAL -> entry.usesSavedCrystalAmount()
						? java.util.Objects.requireNonNullElse(a.getMesoAmount(), 0L)
						: entry.effectiveCrystalPrice(boss.getCrystalPrice()) / entry.getPartySize();
					case MESO_POUCH -> a.getQuantity() * POUCH_UNIT_MESO;
					default -> 0L;
				}).sum();
	}
}
