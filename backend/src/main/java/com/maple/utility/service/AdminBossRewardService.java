package com.maple.utility.service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.maple.utility.config.RedisCacheNames;
import com.maple.utility.dto.request.AdminBossRewardBatchRequest;
import com.maple.utility.dto.request.AdminBossRewardBatchRequest.Change;
import com.maple.utility.dto.request.AdminBossRewardBatchRequest.Target;
import com.maple.utility.dto.response.AdminBossRewardResponse;
import com.maple.utility.dto.response.PageResponse;
import com.maple.utility.entity.BossDropItem;
import com.maple.utility.entity.BossItemAcquisition;
import com.maple.utility.entity.BossItemDetailOptions;
import com.maple.utility.entity.BossItemKind;
import com.maple.utility.entity.BossMaster;
import com.maple.utility.entity.BossPeriodEntry;
import com.maple.utility.entity.MapleCharacter;
import com.maple.utility.entity.ResetPeriod;
import com.maple.utility.entity.SchedulerBossRecord;
import com.maple.utility.entity.BossPeriodEntry.RewardSource;
import com.maple.utility.exception.ApiException;
import com.maple.utility.repository.BossDropItemRepository;
import com.maple.utility.repository.BossItemAcquisitionRepository;
import com.maple.utility.repository.BossMasterRepository;
import com.maple.utility.repository.BossPeriodEntryRepository;
import com.maple.utility.repository.CharacterRepository;
import com.maple.utility.repository.SchedulerBossRecordRepository;
import com.maple.utility.repository.SchedulerMonthlyFinalizationRepository;
import com.maple.utility.repository.UserRepository;
import com.maple.utility.security.JwtAuthentication;

@Service
public class AdminBossRewardService {
	private final AdminAccessService access;
	private final CharacterRepository characters;
	private final UserRepository users;
	private final BossMasterRepository bosses;
	private final BossDropItemRepository items;
	private final BossPeriodEntryRepository periods;
	private final BossItemAcquisitionRepository acquisitions;
	private final SchedulerBossRecordRepository clears;
	private final SchedulerMonthlyFinalizationRepository months;
	private final BossIncomeService income;
	private final CacheManager caches;
	private final EntityManager entityManager;
	private final Clock clock;

	public AdminBossRewardService(AdminAccessService access, CharacterRepository characters, UserRepository users,
			BossMasterRepository bosses, BossDropItemRepository items, BossPeriodEntryRepository periods,
			BossItemAcquisitionRepository acquisitions, SchedulerBossRecordRepository clears,
			SchedulerMonthlyFinalizationRepository months, BossIncomeService income, CacheManager caches,
			EntityManager entityManager, Clock clock) {
		this.access = access;
		this.characters = characters;
		this.users = users;
		this.bosses = bosses;
		this.items = items;
		this.periods = periods;
		this.acquisitions = acquisitions;
		this.clears = clears;
		this.months = months;
		this.income = income;
		this.caches = caches;
		this.entityManager = entityManager;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public PageResponse<AdminBossRewardResponse.Row> list(JwtAuthentication principal, int page, int size) {
		access.requireAdmin(principal.identityUserId());
		if (page < 0 || size < 1 || size > 100) throw invalid("페이지 범위 오류");
		var result = acquisitions.findByCharacter_User_IdAndCharacter_FavoriteTrue(principal.userId(),
				PageRequest.of(page, size, Sort.by(Sort.Order.desc("periodStart"), Sort.Order.desc("id"))));
		return new PageResponse<>(result.getContent().stream().map(this::row).toList(), result.getTotalElements(),
				result.getTotalPages(), page, size);
	}

	@Transactional(readOnly = true)
	public List<AdminBossRewardResponse.Character> characters(JwtAuthentication principal) {
		access.requireAdmin(principal.identityUserId());
		return characters.findByUserIdAndFavoriteTrueOrderBySortOrderAscIdAsc(principal.userId()).stream()
				.map(c -> new AdminBossRewardResponse.Character(c.getId(), c.getCharacterName())).toList();
	}

	@Transactional(readOnly = true)
	public List<AdminBossRewardResponse.Group> options(JwtAuthentication principal, Long characterId,
			LocalDate start, ResetPeriod reset) {
		access.requireAdmin(principal.identityUserId());
		MapleCharacter character = character(principal.userId(), characterId);
		validateStart(start, reset);
		Set<Long> completed = completed(characterId, start, reset);
		return bosses.findByResetPeriodAndActiveTrueOrderBySortOrderAsc(reset).stream()
				.filter(b -> completed.contains(b.getId())).map(b -> {
					BossPeriodEntry period = periods.findByCharacter_IdAndBoss_IdAndPeriodStart(characterId, b.getId(), start).orElse(null);
					Set<Long> saved = rows(new Key(characterId, b.getId(), start)).stream()
							.map(a -> a.getBossDropItem().getId()).collect(Collectors.toSet());
					return new AdminBossRewardResponse.Group(b.getId(), b.getBossName(), b.getDifficulty(), start, end(start, reset),
							period == null ? income.defaultPartySize(character.getId(), b, start) : period.getPartySize(), b.getMaxPartySize(),
							period == null ? b.getCrystalPrice() : period.effectiveCrystalPrice(b.getCrystalPrice()), periodVersion(period),
							items.findByBossIdAndActiveTrueOrderByIdAsc(b.getId()).stream()
									.map(item -> new AdminBossRewardResponse.Item(item.getId(), item.getItemName(), item.getItemKind(),
											item.getDefaultQuantity(), BossItemDetailOptions.optionsFor(item.getItemName()), saved.contains(item.getId()))).toList());
				}).toList();
	}

	@Transactional(readOnly = true)
	public AdminBossRewardResponse.ColumnLabels columnLabels() {
		Set<String> bossNames = new TreeSet<>();
		Set<String> labels = new TreeSet<>();
		for (BossDropItem item : items.findAll()) {
			bossNames.add(item.getBoss().getBossName());
			labels.add(item.getItemName());
			for (String detail : BossItemDetailOptions.optionsFor(item.getItemName())) {
				labels.add(item.getItemName() + " (" + detail + ")");
			}
		}
		return new AdminBossRewardResponse.ColumnLabels(List.copyOf(bossNames), List.copyOf(labels));
	}

	@Transactional
	public void save(JwtAuthentication principal, AdminBossRewardBatchRequest request) {
		access.lockAdmin(principal.identityUserId());
		// 즐겨찾기 변경과 동일한 사용자 잠금을 사용하여 저장 중 관리 범위 변경 방지.
		users.findByIdForUpdate(principal.userId()).orElseThrow(() -> invalid("사용자 없음"));
		Map<Long, BossItemAcquisition> originals = new HashMap<>();
		Set<Long> characterIds = new TreeSet<>();
		for (Change change : request.changes()) {
			if (change.id() == null && change.target() == null) throw invalid("변경 대상 없음");
			if (change.id() != null) {
				BossItemAcquisition original = acquisitions.findByIdAndCharacter_User_Id(change.id(), principal.userId())
						.orElseThrow(() -> missing("획득 기록 없음"));
				if (originals.putIfAbsent(change.id(), original) != null) throw invalid("중복 변경 대상");
				characterIds.add(original.getCharacter().getId());
			}
			if (change.target() != null) characterIds.add(change.target().characterId());
		}
		request.partySizes().forEach(p -> characterIds.add(p.characterId()));
		for (Long id : characterIds) {
			MapleCharacter character = characters.lockForRewards(id).orElseThrow(() -> missing("캐릭터 없음"));
			entityManager.refresh(character);
			if (!character.getUser().getId().equals(principal.userId()) || !character.isFavorite()) throw deniedCharacter();
		}
		Map<Key, BossPeriodEntry> entries = new LinkedHashMap<>();
		Map<Key, BossMaster> selectedBosses = new LinkedHashMap<>();
		Map<Key, Integer> parties = new HashMap<>();
		Set<Key> manual = new HashSet<>();
		for (Change change : request.changes()) {
			BossItemAcquisition original = originals.get(change.id());
			if (original != null) {
				entityManager.refresh(original);
				checkVersion(version(original), change.version());
				Key key = key(original);
				loadEntry(key, change.originalPeriodVersion(), entries, selectedBosses);
				if (original.getBossDropItem().getItemKind() == BossItemKind.CRYSTAL) manual.add(key);
			}
			if (change.target() != null) {
				Target target = change.target();
				Key key = new Key(target.characterId(), target.bossId(), target.periodStart());
				BossMaster boss = loadEntry(key, target.periodVersion(), entries, selectedBosses);
				validateClear(key, boss);
				BossDropItem item = validItem(target, boss);
				if (item.getItemKind() == BossItemKind.CRYSTAL) manual.add(key);
			}
		}
		for (var party : request.partySizes()) {
			Key key = new Key(party.characterId(), party.bossId(), party.periodStart());
			BossMaster boss = loadEntry(key, party.periodVersion(), entries, selectedBosses);
			validateClear(key, boss);
			if (party.partySize() > boss.getMaxPartySize() || parties.putIfAbsent(key, party.partySize()) != null) {
				throw invalid("파티 인원 오류");
			}
			manual.add(key);
		}
		validateDuplicates(request, originals, entries.keySet());
		Set<Key> created = new HashSet<>();
		for (Key key : entries.keySet()) {
			BossMaster boss = selectedBosses.get(key);
			BossPeriodEntry entry = entries.get(key);
			int party = parties.getOrDefault(key, entry == null ? income.defaultPartySize(key.characterId(), boss, key.start()) : entry.getPartySize());
			long price = entry == null ? boss.getCrystalPrice() : entry.effectiveCrystalPrice(boss.getCrystalPrice());
			if (entry == null) {
				// 이전 형식 기록 삭제도 수동 저장으로 남겨 동기화에 의한 재생성 방지.
				entry = periods.save(BossPeriodEntry.create(character(principal.userId(), key.characterId()), boss, key.start(), party));
				entries.put(key, entry);
				created.add(key);
			}
			if (manual.contains(key) || created.contains(key)) entry.saveSnapshot(party, price, RewardSource.MANUAL, LocalDateTime.now(clock));
			else entry.save(party, entry.getCrystalPrice());
		}
		for (Change change : request.changes()) {
			BossItemAcquisition original = originals.get(change.id());
			if (change.target() == null) {
				acquisitions.delete(original);
				continue;
			}
			Target target = change.target();
			Key key = new Key(target.characterId(), target.bossId(), target.periodStart());
			BossPeriodEntry entry = entries.get(key);
			BossDropItem item = validItem(target, selectedBosses.get(key));
			String detail = normalized(target.detailItem());
			Long amount = amount(item, entry, target.quantity());
			if (original == null) acquisitions.save(BossItemAcquisition.createForPeriod(entry, item, target.quantity(), amount, detail));
			else {
				original.moveToPeriod(entry, item);
				original.updateForPeriod(target.quantity(), amount, detail);
			}
		}
		acquisitions.flush();
		for (Key key : entries.keySet()) {
			BossPeriodEntry entry = entries.get(key);
			List<BossItemAcquisition> current = rows(key);
			for (BossItemAcquisition acquisition : current) {
				if (acquisition.getPeriodEntry() == null) acquisition.attachToPeriod(entry);
				if (manual.contains(key) && acquisition.getBossDropItem().getItemKind() == BossItemKind.CRYSTAL) {
					acquisition.updateForPeriod(1, amount(acquisition.getBossDropItem(), entry, 1), acquisition.getDetailItem());
				}
			}
		}
		acquisitions.flush();
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override public void afterCommit() {
				var cache = caches.getCache(RedisCacheNames.SCHEDULER);
				if (cache != null) cache.clear();
			}
		});
	}

	private void validateDuplicates(AdminBossRewardBatchRequest request, Map<Long, BossItemAcquisition> originals, Set<Key> keys) {
		Set<String> finalItems = new HashSet<>();
		for (Key key : keys) {
			for (BossItemAcquisition row : rows(key)) {
				if (!originals.containsKey(row.getId()) && !finalItems.add(key + ":" + row.getBossDropItem().getId())) throw conflict();
			}
		}
		for (Change change : request.changes()) {
			Target t = change.target();
			if (t != null && !finalItems.add(new Key(t.characterId(), t.bossId(), t.periodStart()) + ":" + t.dropItemId())) throw conflict();
		}
	}

	private BossMaster loadEntry(Key key, String expected, Map<Key, BossPeriodEntry> entries, Map<Key, BossMaster> selected) {
		if (!entries.containsKey(key)) {
			BossMaster boss = bosses.findById(key.bossId()).orElseThrow(() -> missing("보스 없음"));
			validateStart(key.start(), boss.getResetPeriod());
			BossPeriodEntry entry = periods.findByCharacter_IdAndBoss_IdAndPeriodStart(key.characterId(), key.bossId(), key.start()).orElse(null);
			if (entry != null) entityManager.refresh(entry);
			entries.put(key, entry);
			selected.put(key, boss);
		}
		checkVersion(periodVersion(entries.get(key)), expected);
		return selected.get(key);
	}

	private BossDropItem validItem(Target target, BossMaster boss) {
		BossDropItem item = items.findById(target.dropItemId()).orElseThrow(() -> missing("아이템 없음"));
		if (!item.isActive() || !item.getBoss().getId().equals(boss.getId()) || !boss.isActive()) throw invalid("보스 보상 오류");
		if (item.getItemKind() == BossItemKind.CRYSTAL && target.quantity() != 1) throw invalid("결정 수량 오류");
		if (item.getItemKind() == BossItemKind.MESO_POUCH && target.quantity() > item.getDefaultQuantity()) throw invalid("주머니 수량 오류");
		String detail = normalized(target.detailItem());
		if (detail != null && !BossItemDetailOptions.optionsFor(item.getItemName()).contains(detail)) throw invalid("상세 아이템 오류");
		return item;
	}

	private void validateClear(Key key, BossMaster boss) {
		if (!completed(key.characterId(), key.start(), boss.getResetPeriod()).contains(boss.getId())) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "BOSS_NOT_CLEARED", "실제 처치 기록 없음");
		}
	}

	private Set<Long> completed(Long characterId, LocalDate start, ResetPeriod reset) {
		if (reset == ResetPeriod.MONTHLY) {
			var finalized = months.findFinalized(characterId, start);
			if (finalized.isPresent()) return finalized.get().bosses().stream().filter(SchedulerMonthlyFinalizationRepository.BossSnapshot::completed)
					.map(SchedulerMonthlyFinalizationRepository.BossSnapshot::bossId).collect(Collectors.toSet());
		}
		return clears.findLatestAutomatic(characterId, start, end(start, reset), reset).stream()
				.filter(SchedulerBossRecord::isCompleted).map(r -> r.getBoss().getId()).collect(Collectors.toSet());
	}

	private MapleCharacter character(Long userId, Long id) {
		MapleCharacter character = characters.findByIdAndUserId(id, userId).orElseThrow(AdminBossRewardService::deniedCharacter);
		if (!character.isFavorite()) throw deniedCharacter();
		return character;
	}

	private AdminBossRewardResponse.Row row(BossItemAcquisition a) {
		BossDropItem item = a.getBossDropItem();
		BossMaster boss = item.getBoss();
		BossPeriodEntry entry = periods.findByCharacter_IdAndBoss_IdAndPeriodStart(a.getCharacter().getId(), boss.getId(), a.getPeriodStart()).orElse(null);
		return new AdminBossRewardResponse.Row(a.getId(), version(a), a.getCharacter().getId(), a.getCharacter().getCharacterName(),
				boss.getId(), boss.getBossName(), boss.getDifficulty(), a.getPeriodStart(), a.getPeriodEnd(), item.getId(),
				item.getItemName(), a.getDetailItem(), a.getQuantity(), item.getItemKind(), a.getMesoAmount(),
				entry == null ? 1 : entry.getPartySize(), boss.getMaxPartySize(),
				entry == null ? boss.getCrystalPrice() : entry.effectiveCrystalPrice(boss.getCrystalPrice()), periodVersion(entry));
	}

	private List<BossItemAcquisition> rows(Key key) {
		return acquisitions.findByCharacter_IdAndPeriodStartAndBossDropItem_Boss_Id(key.characterId(), key.start(), key.bossId());
	}

	private Long amount(BossDropItem item, BossPeriodEntry entry, int quantity) {
		return switch (item.getItemKind()) {
			case CRYSTAL -> entry.effectiveCrystalPrice(item.getBoss().getCrystalPrice()) / entry.getPartySize();
			case MESO_POUCH -> quantity * BossIncomeService.POUCH_UNIT_MESO;
			default -> null;
		};
	}

	private static String version(BossItemAcquisition a) { return String.valueOf(a.getUpdatedAt()); }
	private String periodVersion(BossPeriodEntry entry) {
		if (entry == null) return null;
		String history = rows(new Key(entry.getCharacter().getId(), entry.getBoss().getId(), entry.getPeriodStart())).stream()
				.sorted(java.util.Comparator.comparing(BossItemAcquisition::getId))
				.map(a -> a.getId() + "@" + version(a)).collect(Collectors.joining(","));
		return entry.getSavedAt() + ":" + history;
	}
	private static void checkVersion(String actual, String expected) { if (!Objects.equals(actual, expected)) throw conflict(); }
	private static String normalized(String detail) { return detail == null || detail.isBlank() ? null : detail.strip(); }
	private static Key key(BossItemAcquisition a) { return new Key(a.getCharacter().getId(), a.getBossDropItem().getBoss().getId(), a.getPeriodStart()); }
	private static LocalDate end(LocalDate start, ResetPeriod reset) { return reset == ResetPeriod.WEEKLY ? start.plusDays(6) : start.plusMonths(1).minusDays(1); }
	private static void validateStart(LocalDate start, ResetPeriod reset) {
		if (start == null || reset == null || (reset == ResetPeriod.WEEKLY ? start.getDayOfWeek() != DayOfWeek.THURSDAY : start.getDayOfMonth() != 1)) {
			throw invalid("기간 시작일 오류");
		}
	}
	private static ApiException deniedCharacter() { return new ApiException(HttpStatus.FORBIDDEN, "ADMIN_CHARACTER_ACCESS_DENIED", "관리 가능한 즐겨찾기 캐릭터 아님"); }
	private static ApiException invalid(String message) { return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ADMIN_REWARD", message); }
	private static ApiException missing(String message) { return new ApiException(HttpStatus.NOT_FOUND, "ADMIN_REWARD_NOT_FOUND", message); }
	private static ApiException conflict() { return new ApiException(HttpStatus.CONFLICT, "ADMIN_REWARD_CONFLICT", "보상 기록 변경 또는 중복, 새로고침 필요"); }
	private record Key(Long characterId, Long bossId, LocalDate start) { }
}
