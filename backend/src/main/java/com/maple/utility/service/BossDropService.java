package com.maple.utility.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.maple.utility.config.RedisCacheNames;
import com.maple.utility.dto.request.BossItemAcquisitionCreateRequest;
import com.maple.utility.dto.request.BossPeriodSaveRequest;
import com.maple.utility.dto.response.BossDropItemAcquisitionStatusResponse;
import com.maple.utility.dto.response.BossDropItemResponse;
import com.maple.utility.dto.response.BossItemAcquisitionResponse;
import com.maple.utility.dto.response.BossPeriodResponse;
import com.maple.utility.entity.BossDropItem;
import com.maple.utility.entity.BossItemAcquisition;
import com.maple.utility.entity.BossItemDetailOptions;
import com.maple.utility.entity.BossItemKind;
import com.maple.utility.entity.BossMaster;
import com.maple.utility.entity.BossPeriodEntry;
import com.maple.utility.entity.BossPeriodEntry.RewardSource;
import com.maple.utility.entity.ResetPeriod;
import com.maple.utility.entity.MapleCharacter;
import com.maple.utility.exception.ApiException;
import com.maple.utility.repository.BossDropItemRepository;
import com.maple.utility.repository.BossItemAcquisitionRepository;
import com.maple.utility.repository.BossMasterRepository;
import com.maple.utility.repository.BossPeriodEntryRepository;
import com.maple.utility.repository.CharacterRepository;

@Service
public class BossDropService {

	private final BossMasterRepository bossMasterRepository;
	private final BossDropItemRepository bossDropItemRepository;
	private final BossItemAcquisitionRepository bossItemAcquisitionRepository;
	private final CharacterRepository characterRepository;
	private final BossPeriodEntryRepository bossPeriodEntryRepository;
	private BossIncomeService incomeService;
	private BossClearPolicy clearPolicy;
	private SchedulerService schedulerService;

	@org.springframework.beans.factory.annotation.Autowired
	public void setIncomePolicy(BossIncomeService incomeService, BossClearPolicy clearPolicy, SchedulerService schedulerService) {
		this.incomeService = incomeService;
		this.clearPolicy = clearPolicy;
		this.schedulerService = schedulerService;
	}

	public BossDropService(
			BossMasterRepository bossMasterRepository,
			BossDropItemRepository bossDropItemRepository,
			BossItemAcquisitionRepository bossItemAcquisitionRepository,
			CharacterRepository characterRepository,
			BossPeriodEntryRepository bossPeriodEntryRepository
	) {
		this.bossMasterRepository = bossMasterRepository;
		this.bossDropItemRepository = bossDropItemRepository;
		this.bossItemAcquisitionRepository = bossItemAcquisitionRepository;
		this.characterRepository = characterRepository;
		this.bossPeriodEntryRepository = bossPeriodEntryRepository;
	}

	@Transactional(readOnly = true)
	public List<BossDropItemResponse> getDropItems(Long bossId) {
		findBoss(bossId);
		return activeDropItems(bossId).stream()
				.map(BossDropItemResponse::from)
				.toList();
	}

	/** 결정 → 고정 아이템 → 랜덤 아이템 순서(BossItemKind 선언 순서), 같은 종류 안에서는 id 오름차순 */
	private List<BossDropItem> activeDropItems(Long bossId) {
		return bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(bossId).stream()
				.sorted(Comparator.comparing(BossDropItem::getItemKind))
				.toList();
	}

	@Transactional(readOnly = true)
	public List<BossDropItemAcquisitionStatusResponse> getAcquisitionStatus(
			Long userId,
			Long bossId,
			Long characterId
	) {
		findCharacter(userId, characterId);
		findBoss(bossId);
		List<BossDropItem> dropItems = activeDropItems(bossId);
		if (dropItems.isEmpty()) {
			return List.of();
		}

		List<Long> dropItemIds = dropItems.stream()
				.map(BossDropItem::getId)
				.toList();
		Map<Long, List<BossItemAcquisitionResponse>> acquisitionsByDropItemId = bossItemAcquisitionRepository
				.findByCharacter_IdAndBossDropItem_IdInOrderByAcquiredDateDescIdDesc(characterId, dropItemIds)
				.stream()
				.map(BossItemAcquisitionResponse::from)
				.collect(Collectors.groupingBy(BossItemAcquisitionResponse::bossDropItemId));

		return dropItems.stream()
				.map(dropItem -> BossDropItemAcquisitionStatusResponse.of(
						BossDropItemResponse.from(dropItem),
						acquisitionsByDropItemId.getOrDefault(dropItem.getId(), List.of())
				))
				.toList();
	}

	@Transactional(readOnly = true)
	public BossPeriodResponse getPeriod(Long userId, Long bossId, Long characterId, LocalDate periodStart) {
		findCharacter(userId, characterId);
		BossMaster boss = findBoss(bossId);
		validatePeriodStart(boss, periodStart);
		BossPeriodEntry entry = bossPeriodEntryRepository
				.findByCharacter_IdAndBoss_IdAndPeriodStart(characterId, bossId, periodStart).orElse(null);
		return periodResponse(boss, characterId, periodStart, entry);
	}

	@CacheEvict(cacheNames = RedisCacheNames.SCHEDULER, allEntries = true)
	@Transactional
	public BossPeriodResponse savePeriod(Long userId, Long bossId, BossPeriodSaveRequest request) {
		MapleCharacter character = findCharacter(userId, request.characterId());
		BossMaster boss = findBoss(bossId);
		validatePeriodStart(boss, request.periodStart());
		if (clearPolicy != null && clearPolicy.usesClears(request.periodStart(), boss.getResetPeriod())
				&& schedulerService != null && schedulerService.getPeriodBosses(character, request.periodStart(), boss.getResetPeriod())
						.stream().noneMatch(record -> record.bossId().equals(bossId) && record.isCompleted())) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "BOSS_NOT_CLEARED", "미처치 보스 획득 기록 저장 불가");
		}
		if (request.partySize() < 1 || request.partySize() > boss.getMaxPartySize()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PARTY_SIZE", "파티 인원 오류");
		}
		if (boss.getMaxPartySize() == 1 && boss.getCrystalPrice() == 0
				&& request.crystalPrice() != null && request.crystalPrice() != 0) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CRYSTAL_PRICE", "결정 미지급 보스 가격 수정 불가");
		}
		List<BossDropItem> dropItems = bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(bossId);
		Map<Long, BossDropItem> dropItemsById = dropItems.stream()
				.collect(Collectors.toMap(BossDropItem::getId, item -> item));
		Set<Long> submittedIds = new HashSet<>();
		for (BossPeriodSaveRequest.Item item : request.items()) {
			if (!submittedIds.add(item.bossDropItemId()) || !dropItemsById.containsKey(item.bossDropItemId())) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BOSS_DROP_ITEM", "보스 드랍 아이템 오류");
			}
			BossDropItem submitted = dropItemsById.get(item.bossDropItemId());
			if (submitted.getItemKind() == BossItemKind.MESO_POUCH
					&& (item.quantity() < 1 || item.quantity() > submitted.getDefaultQuantity())) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_POUCH_QUANTITY", "메소 주머니 수량 오류");
			}
			if (item.acquired() && submitted.getItemKind() != BossItemKind.CRYSTAL
					&& submitted.getItemKind() != BossItemKind.MESO_POUCH
					&& item.mesoAmount() != null) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MESO_AMOUNT", "결정석 외 메소 금액 오류");
			}
			String detailItem = normalizeDetailItem(item.detailItem());
			if (detailItem != null && !BossItemDetailOptions
					.optionsFor(dropItemsById.get(item.bossDropItemId()).getItemName()).contains(detailItem)) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DETAIL_ITEM", "상세 획득 아이템 오류");
			}
		}
		characterRepository.lockForRewards(character.getId());
		BossPeriodEntry entry = bossPeriodEntryRepository
				.findByCharacter_IdAndBoss_IdAndPeriodStart(character.getId(), bossId, request.periodStart())
				.orElseGet(() -> bossPeriodEntryRepository.save(BossPeriodEntry.create(
						character, boss, request.periodStart(), request.partySize())));
		long crystalPrice = request.crystalPrice() == null
				? boss.getCrystalPrice() : request.crystalPrice();
		entry.saveSnapshot(request.partySize(), crystalPrice, RewardSource.MANUAL, LocalDateTime.now());
		Map<Long, BossItemAcquisition> existing = new HashMap<>();
		for (BossItemAcquisition acquisition : bossItemAcquisitionRepository.findByPeriodEntry_IdOrderByIdAsc(entry.getId())) {
			BossItemAcquisition duplicate = existing.putIfAbsent(acquisition.getBossDropItem().getId(), acquisition);
			if (duplicate != null) {
				bossItemAcquisitionRepository.delete(acquisition);
			}
		}
		for (BossPeriodSaveRequest.Item item : request.items()) {
			BossItemAcquisition acquisition = existing.remove(item.bossDropItemId());
			if (!item.acquired()) {
				if (acquisition != null) {
					bossItemAcquisitionRepository.delete(acquisition);
				}
				continue;
			}
			BossDropItem dropItem = dropItemsById.get(item.bossDropItemId());
			// 결정과 주머니 메소는 클라이언트 값을 무시하고 서버에서 계산
			Long mesoAmount = dropItem.getItemKind() == BossItemKind.CRYSTAL
					? crystalMeso(crystalPrice, request.partySize())
					: dropItem.getItemKind() == BossItemKind.MESO_POUCH
							? item.quantity() * BossIncomeService.POUCH_UNIT_MESO : null;
			String detailItem = normalizeDetailItem(item.detailItem());
			if (acquisition == null) {
				bossItemAcquisitionRepository.save(BossItemAcquisition.createForPeriod(
						entry, dropItem, item.quantity(), mesoAmount, detailItem));
			} else {
				acquisition.updateForPeriod(item.quantity(), mesoAmount, detailItem);
			}
		}
		bossItemAcquisitionRepository.deleteAll(existing.values());
		bossItemAcquisitionRepository.flush();
		return periodResponse(boss, character.getId(), request.periodStart(), entry);
	}

	private BossPeriodResponse periodResponse(BossMaster boss, Long characterId, LocalDate periodStart, BossPeriodEntry entry) {
		Map<Long, BossItemAcquisition> current = new HashMap<>();
		if (entry != null) {
			for (BossItemAcquisition acquisition : bossItemAcquisitionRepository.findByPeriodEntry_IdOrderByIdAsc(entry.getId())) {
				current.putIfAbsent(acquisition.getBossDropItem().getId(), acquisition);
			}
		}
		Map<Long, BossItemAcquisition> latest = new HashMap<>();
		for (BossItemAcquisition acquisition : bossItemAcquisitionRepository
				.findByCharacter_IdAndBossDropItem_Boss_IdOrderByAcquiredDateDescIdDesc(characterId, boss.getId())) {
			latest.putIfAbsent(acquisition.getBossDropItem().getId(), acquisition);
		}
		int partySize = entry != null ? entry.getPartySize()
				: incomeService != null && clearPolicy != null && clearPolicy.usesClears(periodStart, boss.getResetPeriod())
						? incomeService.defaultPartySize(characterId, boss, periodStart) : 1;
		long crystalPrice = entry == null ? boss.getCrystalPrice() : entry.effectiveCrystalPrice(boss.getCrystalPrice());
		List<BossPeriodResponse.Item> items = activeDropItems(boss.getId())
				.stream().map(dropItem -> {
					BossItemAcquisition saved = current.get(dropItem.getId());
					BossItemAcquisition previous = latest.get(dropItem.getId());
					int quantity = saved != null ? saved.getQuantity()
							: dropItem.getItemKind() == BossItemKind.MESO_POUCH ? dropItem.getDefaultQuantity()
									: previous != null ? previous.getQuantity() : dropItem.getDefaultQuantity();
					Long mesoAmount = switch (dropItem.getItemKind()) {
						case CRYSTAL -> saved != null && entry.usesSavedCrystalAmount()
								? saved.getMesoAmount() : crystalMeso(crystalPrice, partySize);
						case MESO_POUCH -> quantity * BossIncomeService.POUCH_UNIT_MESO;
						default -> null;
					};
					// 저장 이력이 없는 기간은 결정과 메소 주머니를 기본 전량 획득 처리
					boolean acquired = saved != null
							|| (entry == null && (dropItem.getItemKind() == BossItemKind.CRYSTAL
									|| dropItem.getItemKind() == BossItemKind.MESO_POUCH));
					return new BossPeriodResponse.Item(BossDropItemResponse.from(dropItem), acquired, quantity, mesoAmount,
							saved == null ? null : saved.getDetailItem());
				}).toList();
		return new BossPeriodResponse(boss.getId(), characterId, periodStart, partySize, boss.getMaxPartySize(),
				crystalPrice,
				entry == null ? null : entry.getSavedAt(), items);
	}

	private String normalizeDetailItem(String detailItem) {
		return detailItem == null || detailItem.isBlank() ? null : detailItem.strip();
	}

	private Long crystalMeso(long crystalPrice, int partySize) {
		return crystalPrice == 0 ? null : crystalPrice / partySize;
	}

	private void validatePeriodStart(BossMaster boss, LocalDate periodStart) {
		if (periodStart == null || (boss.getResetPeriod() == ResetPeriod.WEEKLY
				? periodStart.getDayOfWeek() != DayOfWeek.THURSDAY
				: periodStart.getDayOfMonth() != 1)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BOSS_PERIOD", "보스 기간 시작일 오류");
		}
	}

	@Transactional
	public BossItemAcquisitionResponse createAcquisition(Long userId, BossItemAcquisitionCreateRequest request) {
		MapleCharacter character = findCharacter(userId, request.characterId());
		BossDropItem bossDropItem = bossDropItemRepository.findById(request.bossDropItemId())
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOSS_DROP_ITEM_NOT_FOUND", "보스 드랍 아이템 없음"));
		BossItemAcquisition acquisition = BossItemAcquisition.create(
				character,
				bossDropItem,
				request.acquiredDate(),
				request.memo()
		);
		return BossItemAcquisitionResponse.from(bossItemAcquisitionRepository.save(acquisition));
	}

	@CacheEvict(cacheNames = RedisCacheNames.SCHEDULER, allEntries = true)
	@Transactional
	public void deleteAcquisition(Long userId, Long id) {
		BossItemAcquisition acquisition = bossItemAcquisitionRepository.findByIdAndCharacter_User_Id(id, userId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOSS_ITEM_ACQUISITION_NOT_FOUND", "보스 드랍 획득 기록 없음"));
		if (!acquisition.getCharacter().isFavorite()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "CHARACTER_NOT_FAVORITE", "즐겨찾기 캐릭터 아님");
		}
		characterRepository.lockForRewards(acquisition.getCharacter().getId());
		var entry = acquisition.getPeriodEntry();
		if (entry != null && entry.getRewardSource() == RewardSource.AUTO) {
			entry.saveSnapshot(entry.getPartySize(), entry.getCrystalPrice(), RewardSource.MANUAL, LocalDateTime.now());
		}
		bossItemAcquisitionRepository.delete(acquisition);
	}

	private BossMaster findBoss(Long bossId) {
		return bossMasterRepository.findById(bossId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOSS_NOT_FOUND", "보스 없음"));
	}

	private MapleCharacter findCharacter(Long userId, Long characterId) {
		MapleCharacter character = characterRepository.findByIdAndUserId(characterId, userId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CHARACTER_NOT_FOUND", "캐릭터 없음"));
		if (!character.isFavorite()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "CHARACTER_NOT_FAVORITE", "즐겨찾기 캐릭터 아님");
		}
		return character;
	}
}
