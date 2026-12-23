package com.maple.utility.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.maple.utility.entity.BossDropItem;
import com.maple.utility.entity.BossItemAcquisition;
import com.maple.utility.entity.BossItemKind;
import com.maple.utility.entity.BossMaster;
import com.maple.utility.entity.BossPeriodEntry;
import com.maple.utility.entity.ResetPeriod;
import com.maple.utility.repository.BossDropItemRepository;
import com.maple.utility.repository.BossItemAcquisitionRepository;
import com.maple.utility.repository.BossPeriodEntryRepository;

class BossIncomeServiceTest {

	private final BossPeriodEntryRepository entries = mock(BossPeriodEntryRepository.class);
	private final BossDropItemRepository drops = mock(BossDropItemRepository.class);
	private final BossItemAcquisitionRepository acquisitions = mock(BossItemAcquisitionRepository.class);
	private final BossIncomeService income = new BossIncomeService(entries, drops, acquisitions);
	private final LocalDate week = LocalDate.of(2026, 12, 17);

	@Test
	void inheritsSameBossPartySizeFromPreviousWeekWithoutSavingCurrentWeek() {
		BossMaster boss = mock(BossMaster.class);
		when(boss.getId()).thenReturn(5L);
		when(boss.getResetPeriod()).thenReturn(ResetPeriod.WEEKLY);
		when(boss.getMaxPartySize()).thenReturn(6);
		when(boss.getCrystalPrice()).thenReturn(2_678_000_000L);
		BossPeriodEntry previous = mock(BossPeriodEntry.class);
		when(previous.getPartySize()).thenReturn(3);
		when(entries.findByCharacter_IdAndBoss_IdAndPeriodStart(1L, 5L, week.minusWeeks(1)))
				.thenReturn(Optional.of(previous));

		assertThat(income.defaultPartySize(1L, boss, week)).isEqualTo(3);
		assertThat(income.income(1L, boss, week, null, true)).isEqualTo(892_666_666L);
		assertThat(income.income(2L, boss, week, null, true)).isEqualTo(2_678_000_000L);
		assertThat(income.income(1L, boss, week, null, false)).isZero();
	}

	@Test
	void pouchUsesCurrentSavedQuantityOrFullDefaultForEachNewClear() {
		BossMaster boss = mock(BossMaster.class);
		when(boss.getId()).thenReturn(5L);
		when(boss.getSeasonNumber()).thenReturn(5);
		when(boss.getMaxPartySize()).thenReturn(1);
		BossDropItem pouch = mock(BossDropItem.class);
		when(pouch.getItemKind()).thenReturn(BossItemKind.MESO_POUCH);
		when(pouch.getDefaultQuantity()).thenReturn(45);
		when(drops.findByBossIdAndActiveTrueOrderByIdAsc(5L)).thenReturn(List.of(pouch));
		BossPeriodEntry saved = mock(BossPeriodEntry.class);
		when(saved.getId()).thenReturn(8L);
		BossItemAcquisition acquired = mock(BossItemAcquisition.class);
		when(acquired.getBossDropItem()).thenReturn(pouch);
		when(acquired.getQuantity()).thenReturn(40);
		when(acquisitions.findByPeriodEntry_IdOrderByIdAsc(8L)).thenReturn(List.of(acquired), List.of());

		assertThat(income.income(1L, boss, week, null, true)).isEqualTo(450_000_000L);
		assertThat(income.income(1L, boss, week, saved, true)).isEqualTo(400_000_000L);
		assertThat(income.income(1L, boss, week, saved, true)).isZero();
		assertThat(income.income(1L, boss, week.plusWeeks(1), null, true)).isEqualTo(450_000_000L);
	}
}
