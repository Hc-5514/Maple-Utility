package com.maple.utility.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.maple.utility.entity.BossItemAcquisition;
import com.maple.utility.entity.BossItemKind;
import com.maple.utility.entity.BossMaster;
import com.maple.utility.entity.BossPeriodEntry;
import com.maple.utility.entity.BossPeriodEntry.RewardSource;
import com.maple.utility.entity.MapleCharacter;
import com.maple.utility.entity.ResetPeriod;
import com.maple.utility.entity.SchedulerBossRecord;
import com.maple.utility.repository.BossDropItemRepository;
import com.maple.utility.repository.BossItemAcquisitionRepository;
import com.maple.utility.repository.BossMasterRepository;
import com.maple.utility.repository.BossPeriodEntryRepository;
import com.maple.utility.repository.BossPeriodSelectionRepository;
import com.maple.utility.repository.CharacterRepository;
import com.maple.utility.repository.SchedulerBossRecordRepository;
import com.maple.utility.repository.SchedulerMonthlyFinalizationRepository;
import com.maple.utility.util.SchedulerPeriodPolicy;

@Service
public class BossCrystalHistoryService {
	private final CharacterRepository characters;
	private final BossMasterRepository bosses;
	private final SchedulerBossRecordRepository records;
	private final SchedulerMonthlyFinalizationRepository months;
	private final BossPeriodSelectionRepository selections;
	private final BossPeriodEntryRepository periods;
	private final BossDropItemRepository items;
	private final BossItemAcquisitionRepository acquisitions;
	private final BossClearPolicy policy;
	private final Clock clock;

	public BossCrystalHistoryService(CharacterRepository characters, BossMasterRepository bosses,
			SchedulerBossRecordRepository records, SchedulerMonthlyFinalizationRepository months,
			BossPeriodSelectionRepository selections, BossPeriodEntryRepository periods,
			BossDropItemRepository items, BossItemAcquisitionRepository acquisitions, BossClearPolicy policy, Clock clock) {
		this.characters = characters;
		this.bosses = bosses;
		this.records = records;
		this.months = months;
		this.selections = selections;
		this.periods = periods;
		this.items = items;
		this.acquisitions = acquisitions;
		this.policy = policy;
		this.clock = clock;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void saveForPeriod(MapleCharacter character, LocalDate date, ResetPeriod reset) {
		LocalDate start = reset == ResetPeriod.WEEKLY ? SchedulerPeriodPolicy.weekStart(date) : date.withDayOfMonth(1);
		if (!policy.usesClears(start, reset)) {
			return;
		}
		// 보상 수동 저장과 직렬화하여 사용자 선택과 자동 저장의 충돌 방지.
		characters.lockForRewards(character.getId()).orElseThrow();
		Set<Long> completed = completedBosses(character.getId(), start, reset);
		if (completed.isEmpty()) {
			return;
		}
		LocalDate previous = reset == ResetPeriod.WEEKLY ? start.minusWeeks(1) : start.minusMonths(1);
		var previousEntries = periods.findByCharacter_IdAndPeriodStart(character.getId(), previous);
		Set<Long> previousClears = previousEntries.isEmpty() ? Set.of() : completedBosses(character.getId(), previous, reset);
		var previousParties = previousEntries.stream()
				.filter(entry -> entry.getResetPeriod() == reset && previousClears.contains(entry.getBoss().getId()))
				.collect(Collectors.toMap(entry -> entry.getBoss().getId(), BossPeriodEntry::getPartySize));
		for (BossMaster boss : bosses.findAllById(completed)) {
			if (boss.isActive() && boss.getResetPeriod() == reset && boss.getCrystalPrice() > 0) {
				int partySize = Math.min(boss.getMaxPartySize(), previousParties.getOrDefault(boss.getId(), 1));
				saveCrystal(character, boss, start, partySize);
			}
		}
	}

	private void saveCrystal(MapleCharacter character, BossMaster boss, LocalDate start, int partySize) {
		var existing = periods.findByCharacter_IdAndBoss_IdAndPeriodStart(character.getId(), boss.getId(), start);
		if (existing.isPresent() && existing.get().getRewardSource() != RewardSource.AUTO) {
			return;
		}
		var crystals = items.findByBossIdAndActiveTrueOrderByIdAsc(boss.getId()).stream()
				.filter(item -> item.getItemKind() == BossItemKind.CRYSTAL).toList();
		if (crystals.size() != 1) {
			throw new IllegalStateException("결정석 카탈로그 불일치: bossId=" + boss.getId());
		}
		var crystal = crystals.getFirst();
		var entry = existing.orElseGet(() -> BossPeriodEntry.create(character, boss, start, partySize));
		long price = entry.effectiveCrystalPrice(boss.getCrystalPrice());
		long amount = price / partySize;
		List<BossItemAcquisition> saved = existing.isPresent()
				? acquisitions.findByPeriodEntry_IdOrderByIdAsc(entry.getId()).stream()
						.filter(item -> item.getBossDropItem().getItemKind() == BossItemKind.CRYSTAL).toList()
				: acquisitions.findByCharacter_IdAndBossDropItem_IdAndPeriodStartAndPeriodEntryIsNull(
						character.getId(), crystal.getId(), start);
		if (saved.size() > 1 || (existing.isPresent() && saved.isEmpty())) {
			throw new IllegalStateException("자동 결정석 획득 기록 불일치: bossId=" + boss.getId());
		}
		if (existing.isPresent() && entry.getPartySize() == partySize
				&& Objects.equals(saved.getFirst().getMesoAmount(), amount)) {
			return;
		}
		entry.saveSnapshot(partySize, price, RewardSource.AUTO, LocalDateTime.now(clock));
		if (existing.isEmpty()) {
			periods.save(entry);
		}
		if (saved.isEmpty()) {
			acquisitions.save(BossItemAcquisition.createForPeriod(entry, crystal, 1, amount, null));
		} else {
			var acquisition = saved.getFirst();
			acquisition.attachToPeriod(entry);
			acquisition.updateForPeriod(1, amount, acquisition.getDetailItem());
		}
	}

	private Set<Long> completedBosses(Long characterId, LocalDate start, ResetPeriod reset) {
		boolean clearMode = policy.usesClears(start, reset);
		LocalDate end = reset == ResetPeriod.WEEKLY ? start.plusDays(6) : start.plusMonths(1).minusDays(1);
		var finalized = reset == ResetPeriod.MONTHLY ? months.findFinalized(characterId, start)
				: Optional.<SchedulerMonthlyFinalizationRepository.FinalSnapshot>empty();
		Set<Long> completed;
		if (finalized.isPresent()) {
			completed = finalized.get().bosses().stream().filter(SchedulerMonthlyFinalizationRepository.BossSnapshot::completed)
					.map(SchedulerMonthlyFinalizationRepository.BossSnapshot::bossId).collect(Collectors.toSet());
			if (!clearMode) {
				records.findManualMonthly(characterId, start, end).forEach(row -> applyStatus(completed, row));
			}
		} else {
			List<SchedulerBossRecord> latest = clearMode ? records.findLatestAutomatic(characterId, start, end, reset)
					: records.findLatestByCharacterIdAndRecordDateBetweenAndResetPeriod(characterId, start, end, reset);
			completed = latest.stream().filter(SchedulerBossRecord::isCompleted)
					.map(row -> row.getBoss().getId()).collect(Collectors.toSet());
		}
		if (!clearMode) {
			selections.findByCharacter_IdAndPeriodStartAndResetPeriod(characterId, start, reset).forEach(selection -> {
				Long bossId = selection.getBoss().getId();
				if (selection.isVisible() && selection.isCompleted()) {
					completed.add(bossId);
				} else {
					completed.remove(bossId);
				}
			});
		}
		return completed;
	}

	private void applyStatus(Set<Long> completed, SchedulerBossRecord row) {
		if (row.isCompleted()) {
			completed.add(row.getBoss().getId());
		} else {
			completed.remove(row.getBoss().getId());
		}
	}
}
