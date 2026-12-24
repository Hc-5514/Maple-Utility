package com.maple.utility.service;

import com.maple.utility.util.SchedulerPeriodPolicy;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.maple.utility.config.RedisCacheNames;
import com.maple.utility.dto.request.ManualBossRecordSaveRequest;
import com.maple.utility.dto.response.BossCandidateResponse;
import com.maple.utility.dto.response.SchedulerBossDetailResponse;
import com.maple.utility.dto.response.SchedulerBossResponse;
import com.maple.utility.dto.response.SchedulerCharacterSummaryResponse;
import com.maple.utility.dto.response.SchedulerDailyResponse;
import com.maple.utility.dto.response.SchedulerSummaryResponse;
import com.maple.utility.dto.response.SchedulerWeeklyResponse;
import com.maple.utility.dto.response.TaskSummary;
import com.maple.utility.entity.BossItemKind;
import com.maple.utility.entity.BossMaster;
import com.maple.utility.entity.BossPeriodEntry;
import com.maple.utility.entity.BossPeriodSelection;
import com.maple.utility.entity.MapleCharacter;
import com.maple.utility.entity.ResetPeriod;
import com.maple.utility.entity.SchedulerBossRecord;
import com.maple.utility.entity.SchedulerDailyRecord;
import com.maple.utility.entity.SchedulerWeeklyRecord;
import com.maple.utility.exception.ApiException;
import com.maple.utility.repository.BossMasterRepository;
import com.maple.utility.repository.BossPeriodEntryRepository;
import com.maple.utility.repository.BossPeriodSelectionRepository;
import com.maple.utility.repository.BossItemAcquisitionRepository;
import com.maple.utility.repository.CharacterRepository;
import com.maple.utility.repository.SchedulerBossRecordRepository;
import com.maple.utility.repository.SchedulerDailyRecordRepository;
import com.maple.utility.repository.SchedulerWeeklyRecordRepository;
import com.maple.utility.repository.SyncJobRepository;
import com.maple.utility.repository.SchedulerMonthlyFinalizationRepository;

@Service
public class SchedulerService {

	private static final int WEEKLY_BOSS_LIMIT = 12;
	private static final int MONTHLY_BOSS_LIMIT = 1;

	private final CharacterRepository characterRepository;
	private final SchedulerDailyRecordRepository dailyRecordRepository;
	private final SchedulerWeeklyRecordRepository weeklyRecordRepository;
	private final SchedulerBossRecordRepository bossRecordRepository;
	private final BossMasterRepository bossMasterRepository;
	private final BossPeriodSelectionRepository bossPeriodSelectionRepository;
	private final BossPeriodEntryRepository bossPeriodEntryRepository;
	private final BossItemAcquisitionRepository bossItemAcquisitionRepository;
	private final SchedulerSyncService schedulerSyncService;
	private final SyncJobRepository syncJobRepository;
	private final Clock clock;
	private final SchedulerMonthlyFinalizationRepository monthlyFinalizations;
	private BossClearPolicy clearPolicy;
	private BossIncomeService incomeService;

	@org.springframework.beans.factory.annotation.Autowired
	public void configureClearRecords(BossClearPolicy clearPolicy, BossIncomeService incomeService) {
		this.clearPolicy = clearPolicy;
		this.incomeService = incomeService;
	}

	private boolean clearMode(LocalDate start, ResetPeriod period) {
		return clearPolicy != null && clearPolicy.usesClears(start, period);
	}


	public SchedulerService(
			CharacterRepository characterRepository,
			SchedulerDailyRecordRepository dailyRecordRepository,
			SchedulerWeeklyRecordRepository weeklyRecordRepository,
			SchedulerBossRecordRepository bossRecordRepository,
			BossMasterRepository bossMasterRepository,
			BossPeriodSelectionRepository bossPeriodSelectionRepository,
			BossPeriodEntryRepository bossPeriodEntryRepository,
			BossItemAcquisitionRepository bossItemAcquisitionRepository,
			SchedulerSyncService schedulerSyncService,
			SyncJobRepository syncJobRepository,
			Clock clock,
			SchedulerMonthlyFinalizationRepository monthlyFinalizations
	) {
		this.characterRepository = characterRepository;
		this.dailyRecordRepository = dailyRecordRepository;
		this.weeklyRecordRepository = weeklyRecordRepository;
		this.bossRecordRepository = bossRecordRepository;
		this.bossMasterRepository = bossMasterRepository;
		this.bossPeriodSelectionRepository = bossPeriodSelectionRepository;
		this.bossPeriodEntryRepository = bossPeriodEntryRepository;
		this.bossItemAcquisitionRepository = bossItemAcquisitionRepository;
		this.schedulerSyncService = schedulerSyncService;
		this.syncJobRepository = syncJobRepository;
		this.clock = clock;
		this.monthlyFinalizations = monthlyFinalizations;
	}

	@Cacheable(cacheNames = RedisCacheNames.SCHEDULER, key = "#root.target.summaryCacheKey(#userId, #date)")
	@Transactional(readOnly = true)
	public SchedulerSummaryResponse getSummary(Long userId, LocalDate date) {
		LocalDate targetDate = dateOrToday(date);
		LocalDate weekStartDate = weekStartDate(targetDate);
		List<MapleCharacter> favoriteCharacters = characterRepository.findByUserIdAndFavoriteTrueOrderBySortOrderAscIdAsc(userId);
		List<Long> characterIds = favoriteCharacters.stream()
				.map(MapleCharacter::getId)
				.toList();
		if (characterIds.isEmpty()) {
			return new SchedulerSummaryResponse(List.of(), latestCompletedAt(userId));
		}

		List<SchedulerDailyRecord> dailyRecords = dailyRecordRepository.findByCharacterIdInAndRecordDateOrderByCharacterIdAscIdAsc(characterIds, targetDate);
		List<SchedulerWeeklyRecord> weeklyRecords = weeklyRecordRepository.findByCharacterIdInAndWeekStartDateOrderByCharacterIdAscIdAsc(characterIds, weekStartDate);
		List<SchedulerBossRecord> weeklyBossRecords = bossRecordRepository.findLatestByCharacterIdInAndRecordDateBetweenAndResetPeriod(characterIds, weekStartDate, targetDate, ResetPeriod.WEEKLY);
		List<SchedulerBossRecord> monthlyBossRecords = bossRecordRepository.findLatestByCharacterIdInAndRecordDateBetweenAndResetPeriod(characterIds, targetDate.withDayOfMonth(1), targetDate, ResetPeriod.MONTHLY);

		Map<Long, List<SchedulerDailyRecord>> dailyByChar = dailyRecords.stream().collect(Collectors.groupingBy(r -> r.getCharacter().getId()));
		Map<Long, List<SchedulerWeeklyRecord>> weeklyByChar = weeklyRecords.stream().collect(Collectors.groupingBy(r -> r.getCharacter().getId()));

		Map<Long, List<SchedulerBossRecord>> weeklyBossByChar = weeklyBossRecords.stream().collect(Collectors.groupingBy(r -> r.getCharacter().getId()));
		Map<Long, List<SchedulerBossRecord>> monthlyBossByChar = monthlyBossRecords.stream().collect(Collectors.groupingBy(r -> r.getCharacter().getId()));

		List<SchedulerCharacterSummaryResponse> characters = favoriteCharacters.stream()
				.map(character -> {
					Long id = character.getId();
					List<SchedulerDailyRecord> daily = dailyByChar.getOrDefault(id, List.of());
					List<SchedulerWeeklyRecord> weekly = weeklyByChar.getOrDefault(id, List.of());
					List<SchedulerBossResponse> weeklyBoss = bossResponsesForPeriod(character, targetDate, ResetPeriod.WEEKLY, weeklyBossByChar.getOrDefault(id, List.of()));
					List<SchedulerBossResponse> monthlyBoss = bossResponsesForPeriod(character, targetDate, ResetPeriod.MONTHLY, monthlyBossByChar.getOrDefault(id, List.of()), targetDate);
					return new SchedulerCharacterSummaryResponse(
							id,
							character.getCharacterName(),
							character.getCharacterLevel(),
							character.getCharacterClass(),
							character.getCharacterImage(),
							character.getWorldName(),
							new TaskSummary((int) daily.stream().filter(r -> r.getCompletedCount() == r.getTotalCount()).count(), daily.size()),
							new TaskSummary((int) weekly.stream().filter(SchedulerWeeklyRecord::isCompleted).count(), weekly.size()),
							summaryFor(ordinary(weeklyBoss, clearMode(weekStartDate, ResetPeriod.WEEKLY)), WEEKLY_BOSS_LIMIT, clearMode(weekStartDate, ResetPeriod.WEEKLY)),
							summaryFor(monthlyBoss, MONTHLY_BOSS_LIMIT, clearMode(targetDate.withDayOfMonth(1), ResetPeriod.MONTHLY)),
							!daily.isEmpty() || !weekly.isEmpty() || !weeklyBossByChar.getOrDefault(id, List.of()).isEmpty()
									|| !weeklyBoss.isEmpty() || !monthlyBoss.isEmpty(),
							seasonSummary(character, weeklyBoss, weekStartDate)
					);
				})
				.toList();

		LocalDateTime recordSyncedAt = Stream.of(
						dailyRecords.stream().map(SchedulerDailyRecord::getSyncedAt),
						weeklyRecords.stream().map(SchedulerWeeklyRecord::getSyncedAt),
						weeklyBossRecords.stream().map(SchedulerBossRecord::getSyncedAt),
						monthlyBossRecords.stream().map(SchedulerBossRecord::getSyncedAt),
						characterIds.stream().flatMap(id -> monthlyFinalizations.findFinalized(id, targetDate.withDayOfMonth(1)).stream())
								.filter(snapshot -> !snapshot.recordDate().isAfter(targetDate)).map(snapshot -> snapshot.finalizedAt())
				).flatMap(s -> s)
				.filter(t -> t != null)
				.max(Comparator.naturalOrder())
				.orElse(null);
		LocalDateTime jobCompletedAt = latestCompletedAt(userId);
		LocalDateTime syncedAt = recordSyncedAt == null ? jobCompletedAt
				: jobCompletedAt == null || recordSyncedAt.isAfter(jobCompletedAt) ? recordSyncedAt : jobCompletedAt;

		return new SchedulerSummaryResponse(characters, syncedAt);
	}

	public String summaryCacheKey(Long userId, LocalDate date) {
		return "summary:v4:" + userId + ":" + dateOrToday(date);
	}

	private LocalDateTime latestCompletedAt(Long userId) {
		return syncJobRepository.latestCompleted(userId, "SCHEDULER")
				.map(job -> job.completedAt()).orElse(null);
	}

	@Cacheable(cacheNames = RedisCacheNames.SCHEDULER, key = "'daily:' + #userId + ':' + #characterId + ':' + #date")
	@Transactional(readOnly = true)
	public List<SchedulerDailyResponse> getDaily(Long userId, Long characterId, LocalDate date) {
		MapleCharacter character = findCharacter(userId, characterId);
		return dailyRecordRepository.findByCharacterIdAndRecordDateOrderByIdAsc(character.getId(), dateOrToday(date)).stream()
				.map(SchedulerDailyResponse::from)
				.toList();
	}

	@Cacheable(cacheNames = RedisCacheNames.SCHEDULER, key = "'weekly:' + #userId + ':' + #characterId + ':' + #date")
	@Transactional(readOnly = true)
	public List<SchedulerWeeklyResponse> getWeekly(Long userId, Long characterId, LocalDate date) {
		MapleCharacter character = findCharacter(userId, characterId);
		return weeklyRecordRepository.findByCharacterIdAndWeekStartDateOrderByIdAsc(character.getId(), weekStartDate(dateOrToday(date))).stream()
				.map(SchedulerWeeklyResponse::from)
				.toList();
	}

	@Cacheable(cacheNames = RedisCacheNames.SCHEDULER, key = "'boss:v4:' + #userId + ':' + #characterId + ':' + #weeklyDate + ':' + #monthlyDate + ':' + #legacyDate + ':' + #root.target.today()")
	@Transactional(readOnly = true)
	public SchedulerBossDetailResponse getBoss(
			Long userId,
			Long characterId,
			LocalDate weeklyDate,
			LocalDate monthlyDate,
			LocalDate legacyDate
	) {
		MapleCharacter character = findCharacter(userId, characterId);
		LocalDate weeklyTargetDate = dateOrToday(weeklyDate != null ? weeklyDate : legacyDate);
		LocalDate monthlyTargetDate = dateOrToday(monthlyDate != null ? monthlyDate : legacyDate);
		LocalDate week = periodStart(weeklyTargetDate, ResetPeriod.WEEKLY);
		boolean weeklyClear = clearMode(week, ResetPeriod.WEEKLY);
		boolean monthlyClear = clearMode(periodStart(monthlyTargetDate, ResetPeriod.MONTHLY), ResetPeriod.MONTHLY);
		List<SchedulerBossResponse> weekly = bossResponsesForPeriod(character, weeklyTargetDate, ResetPeriod.WEEKLY);
		return new SchedulerBossDetailResponse(
				ordinary(weekly, weeklyClear),
				bossResponsesForPeriod(character, monthlyTargetDate, ResetPeriod.MONTHLY),
				false, false, weeklyClear, monthlyClear,
				weeklyClear ? seasonal(weekly) : List.of(),
				weeklyClear ? seasonCandidates(character, week).stream().map(BossCandidateResponse::from).toList() : List.of());

	}

	@Transactional(readOnly = true)
	public List<BossCandidateResponse> getBossCandidates(Long userId, Long characterId, ResetPeriod resetPeriod) {
		findCharacter(userId, characterId);
		return bossMasterRepository.findByResetPeriodAndActiveTrueOrderBySortOrderAsc(resetPeriod).stream()
				.map(BossCandidateResponse::from)
				.toList();
	}

	@CacheEvict(cacheNames = RedisCacheNames.SCHEDULER, allEntries = true)
	@Transactional
	public List<SchedulerBossResponse> addBossesToPeriod(Long userId, Long characterId, ManualBossRecordSaveRequest request) {
		MapleCharacter character = findCharacter(userId, characterId);
		LocalDate start = periodStart(request.periodStart(), request.resetPeriod());
		assertCustomizable(start, request.resetPeriod());
		if (request.bossIds().stream().distinct().count() != request.bossIds().size()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "DUPLICATE_BOSS_SELECTION", "중복 보스 선택");
		}
		Map<Long, BossMaster> candidates = bossMasterRepository
				.findByResetPeriodAndActiveTrueOrderBySortOrderAsc(request.resetPeriod()).stream()
				.collect(Collectors.toMap(BossMaster::getId, boss -> boss));
		if (request.bossIds().stream().anyMatch(id -> !candidates.containsKey(id))) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BOSS_SELECTION", "활성 보스 후보 아님");
		}
		Map<Long, BossPeriodSelection> selections = bossPeriodSelectionRepository
				.findByCharacter_IdAndPeriodStartAndResetPeriod(characterId, start, request.resetPeriod()).stream()
				.collect(Collectors.toMap(selection -> selection.getBoss().getId(), selection -> selection));
		List<SchedulerBossResponse> existing = bossResponsesForPeriod(character, start, request.resetPeriod());
		var existingBossIds = existing.stream().map(SchedulerBossResponse::bossId).collect(Collectors.toSet());
		List<String> addedBossNames = request.bossIds().stream()
				.filter(id -> !existingBossIds.contains(id))
				.map(id -> candidates.get(id).getBossName())
				.toList();
		validateBossSelection(request.resetPeriod(), existing.stream().map(SchedulerBossResponse::bossName).toList(), addedBossNames);
		for (Long bossId : request.bossIds()) {
			BossPeriodSelection selection = selections.get(bossId);
			if (selection == null) {
				bossPeriodSelectionRepository.save(BossPeriodSelection.create(character, candidates.get(bossId), start, true));
			} else {
				selection.setVisible(true);
			}
		}
		return bossResponsesForPeriod(character, start, request.resetPeriod());
	}

	@CacheEvict(cacheNames = RedisCacheNames.SCHEDULER, allEntries = true)
	@Transactional
	public void hideBossFromPeriod(Long userId, Long characterId, Long bossId, LocalDate date, ResetPeriod resetPeriod) {
		MapleCharacter character = findCharacter(userId, characterId);
		BossMaster boss = bossMasterRepository.findById(bossId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOSS_NOT_FOUND", "보스 없음"));
		if (boss.getResetPeriod() != resetPeriod) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BOSS_SELECTION", "보스 주기 불일치");
		}
		LocalDate start = periodStart(date, resetPeriod);
		assertCustomizable(start, resetPeriod);
		LocalDate end = resetPeriod == ResetPeriod.WEEKLY ? start.plusDays(6) : start.plusMonths(1).minusDays(1);
		BossPeriodSelection selection = bossPeriodSelectionRepository
				.findByCharacter_IdAndBoss_IdAndPeriodStart(characterId, bossId, start)
				.orElseGet(() -> bossPeriodSelectionRepository.save(BossPeriodSelection.create(character, boss, start, false)));
		selection.setVisible(false);
		bossItemAcquisitionRepository.deleteAll(bossItemAcquisitionRepository
				.findByCharacter_IdAndBossDropItem_Boss_IdAndAcquiredDateBetween(characterId, bossId, start, end));
		bossPeriodEntryRepository.deleteByCharacter_IdAndBoss_IdAndPeriodStart(characterId, bossId, start);
	}

	@CacheEvict(cacheNames = RedisCacheNames.SCHEDULER, allEntries = true)
	@Transactional
	public List<SchedulerBossResponse> saveManualBossRecords(
			Long userId,
			Long characterId,
			ManualBossRecordSaveRequest request
	) {
		MapleCharacter character = findCharacter(userId, characterId);
		LocalDate periodStart = periodStart(request.periodStart(), request.resetPeriod());
		assertCustomizable(periodStart, request.resetPeriod());
		if (request.bossIds().size() > selectionLimit(request.resetPeriod())) {
			throw selectionLimitExceeded(request.resetPeriod());
		}
		if (request.bossIds().stream().distinct().count() != request.bossIds().size()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "DUPLICATE_BOSS_SELECTION", "중복 보스 선택");
		}
		if (!bossResponsesForPeriod(character, periodStart, request.resetPeriod()).isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "BOSS_RECORD_EXISTS", "선택 기간 보스 기록 존재");
		}

		Map<Long, BossMaster> bossesById = bossMasterRepository
				.findByResetPeriodAndActiveTrueOrderBySortOrderAsc(request.resetPeriod())
				.stream()
				.collect(Collectors.toMap(BossMaster::getId, boss -> boss));
		List<BossMaster> selected = request.bossIds().stream().map(bossesById::get).toList();
		if (selected.stream().anyMatch(boss -> boss == null)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BOSS_SELECTION", "활성 보스 후보 아님");
		}
		validateBossSelection(request.resetPeriod(), List.of(), selected.stream().map(BossMaster::getBossName).toList());

		return bossRecordRepository.saveAll(selected.stream()
				.map(boss -> SchedulerBossRecord.create(character, boss, periodStart, request.resetPeriod(), true, null))
				.toList()).stream()
				.sorted(Comparator.comparing(record -> record.getBoss().getSortOrder()))
				.map(SchedulerBossResponse::from)
				.toList();
	}

	/** 이전 기간은 기존 목록·카운트를 유지하고 전환 후에만 시즌 보스 분리. */
	private List<SchedulerBossResponse> ordinary(List<SchedulerBossResponse> rows, boolean clear) {
		return clear ? rows.stream().filter(r -> r.seasonNumber() == null).toList() : rows;
	}

	private List<SchedulerBossResponse> seasonal(List<SchedulerBossResponse> rows) {
		return rows.stream().filter(r -> r.seasonNumber() != null).toList();
	}

	private TaskSummary summaryFor(List<SchedulerBossResponse> rows, int limit, boolean clear) {
		return clear ? new TaskSummary((int) rows.stream().filter(SchedulerBossResponse::isCompleted).count(), limit)
				: bossSummary(rows, limit);
	}

	private TaskSummary seasonSummary(MapleCharacter character, List<SchedulerBossResponse> rows, LocalDate start) {
		if (!clearMode(start, ResetPeriod.WEEKLY)) return null;
		List<SchedulerBossResponse> seasonal = seasonal(rows);
		if (seasonal.isEmpty() && seasonCandidates(character, start).isEmpty()) return null;
		return new TaskSummary((int) seasonal.stream().filter(SchedulerBossResponse::isCompleted).count(), 1);
	}

	private boolean challengers(MapleCharacter character) {
		return Set.of("챌린저스", "챌린저스2", "챌린저스3", "챌린저스4").contains(character.getWorldName() == null ? "" : character.getWorldName());
	}

	private List<BossMaster> seasonCandidates(MapleCharacter character, LocalDate start) {
		if (!challengers(character)) return List.of();
		return bossMasterRepository.findByResetPeriodAndActiveTrueOrderBySortOrderAsc(ResetPeriod.WEEKLY).stream()
				.filter(b -> b.getSeasonNumber() != null && inSeason(b, start.plusDays(6), start))
				.toList();
	}

	private boolean inSeason(BossMaster boss, LocalDate end, LocalDate start) {
		return boss.getSeasonStart() != null && boss.getSeasonEnd() != null
				&& !end.isBefore(boss.getSeasonStart()) && !start.isAfter(boss.getSeasonEnd());
	}

	private int selectionLimit(ResetPeriod resetPeriod) {
		return resetPeriod == ResetPeriod.WEEKLY ? WEEKLY_BOSS_LIMIT : MONTHLY_BOSS_LIMIT;
	}

	private ApiException selectionLimitExceeded(ResetPeriod resetPeriod) {
		return resetPeriod == ResetPeriod.WEEKLY
				? new ApiException(HttpStatus.BAD_REQUEST, "WEEKLY_BOSS_LIMIT_EXCEEDED", "주간 보스 선택 한도 초과")
				: new ApiException(HttpStatus.BAD_REQUEST, "MONTHLY_BOSS_LIMIT_EXCEEDED", "월간 보스 선택 한도 초과");
	}

	/** Cleared bosses out of the in-game clear limit; the number of scheduler entries is irrelevant. */
	private TaskSummary bossSummary(List<SchedulerBossResponse> bosses, int clearLimit) {
		if (bosses.isEmpty()) {
			return new TaskSummary(0, 0);
		}
		return new TaskSummary((int) bosses.stream().filter(SchedulerBossResponse::isCompleted).count(), clearLimit);
	}

	/** Applies only to user customization; synced Nexon snapshots may exceed the clearable limit. */
	private void validateBossSelection(ResetPeriod resetPeriod, List<String> existingNames, List<String> addedNames) {
		if (addedNames.isEmpty()) {
			return;
		}
		if (existingNames.size() + addedNames.size() > selectionLimit(resetPeriod)) {
			throw selectionLimitExceeded(resetPeriod);
		}
		if (addedNames.stream().distinct().count() != addedNames.size()
				|| addedNames.stream().anyMatch(existingNames::contains)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "BOSS_DIFFICULTY_DUPLICATED", "보스당 1개 난이도만 선택 가능");
		}
	}

	/** Recent weeks and every month overlapping them mirror the Nexon scheduler and are not customizable. */
	private boolean isCustomizable(LocalDate periodStart, ResetPeriod resetPeriod) {
		return SchedulerPeriodPolicy.customizable(periodStart, resetPeriod, LocalDate.now(clock));
	}

	private void assertCustomizable(LocalDate periodStart, ResetPeriod resetPeriod) {
		if (!isCustomizable(periodStart, resetPeriod)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "BOSS_PERIOD_LOCKED", "최근 스케줄러 기간 보스 변경 불가");
		}
	}

	public LocalDate today() {
		return LocalDate.now(clock);
	}

	@Cacheable(cacheNames = RedisCacheNames.SCHEDULER, key = "'guild:' + #userId + ':' + #characterId + ':' + #date")
	@Transactional(readOnly = true)
	public List<SchedulerWeeklyResponse> getGuild(Long userId, Long characterId, LocalDate date) {
		return getWeekly(userId, characterId, date).stream()
				.filter(response -> response.contentName().contains("길드") || response.contentName().toLowerCase().contains("guild"))
				.toList();
	}

	@CacheEvict(cacheNames = RedisCacheNames.SCHEDULER, allEntries = true)
	@Transactional
	public SchedulerSummaryResponse sync(Long userId) {
		List<MapleCharacter> characters = characterRepository.findByUserIdOrderBySortOrderAscIdAsc(userId);
		schedulerSyncService.syncCharacters(userId, characters);
		return getSummary(userId, LocalDate.now(clock));
	}

	private MapleCharacter findCharacter(Long userId, Long characterId) {
		MapleCharacter character = characterRepository.findByIdAndUserId(characterId, userId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CHARACTER_NOT_FOUND", "캐릭터 없음"));
		if (!character.isFavorite()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "CHARACTER_NOT_FAVORITE", "즐겨찾기 캐릭터 아님");
		}
		return character;
	}

	private LocalDate dateOrToday(LocalDate date) {
		return date == null ? LocalDate.now(clock) : date;
	}

	private LocalDate weekStartDate(LocalDate date) {
		return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.THURSDAY));
	}

	private List<SchedulerBossRecord> bossRecordsForPeriod(Long characterId, LocalDate date, ResetPeriod resetPeriod) {
		LocalDate start = periodStart(date, resetPeriod);
		LocalDate end = resetPeriod == ResetPeriod.WEEKLY ? start.plusDays(6) : start.plusMonths(1).minusDays(1);
		return bossRecordRepository.findLatestByCharacterIdAndRecordDateBetweenAndResetPeriod(
				characterId, start, end, resetPeriod);
	}

	private List<SchedulerBossResponse> bossResponsesForPeriod(MapleCharacter character, LocalDate date, ResetPeriod resetPeriod) {
		return bossResponsesForPeriod(character, date, resetPeriod, bossRecordsForPeriod(character.getId(), date, resetPeriod));
	}

	private List<SchedulerBossResponse> bossResponsesForPeriod(
			MapleCharacter character, LocalDate date, ResetPeriod resetPeriod, List<SchedulerBossRecord> snapshots) {
		LocalDate cutoff = resetPeriod == ResetPeriod.MONTHLY ? periodStart(date, resetPeriod).plusMonths(1).minusDays(1)
				: periodStart(date, resetPeriod).plusDays(6);
		return bossResponsesForPeriod(character, date, resetPeriod, snapshots, cutoff);
	}

	private List<SchedulerBossResponse> bossResponsesForPeriod(MapleCharacter character, LocalDate date,
			ResetPeriod resetPeriod, List<SchedulerBossRecord> snapshots, LocalDate cutoff) {
		LocalDate start = periodStart(date, resetPeriod);
		boolean clear = clearMode(start, resetPeriod);
		if (clear) {
			LocalDate end = resetPeriod == ResetPeriod.WEEKLY ? start.plusDays(6) : start.plusMonths(1).minusDays(1);
			// 기존 수동 행이 최신 자동 행을 가리지 않도록 DB 조회부터 분리.
			snapshots = bossRecordRepository.findLatestAutomatic(character.getId(), start, end.isBefore(cutoff) ? end : cutoff, resetPeriod);
		}
		Map<Long, SchedulerBossResponse> records = new LinkedHashMap<>();
		Map<Long, BossMaster> bosses = new LinkedHashMap<>();
		for (SchedulerBossRecord record : snapshots) {
			BossMaster boss = record.getBoss();
			// 정규 시즌 종료 후 재오픈한 메이린 미션은 원래 시즌 주머니 보상 집계에서 제외.
			if (clear && boss.getSeasonNumber() != null && !inSeason(boss, record.getRecordDate(), record.getRecordDate())) {
				continue;
			}
			records.put(record.getBoss().getId(), SchedulerBossResponse.from(record));
			bosses.put(record.getBoss().getId(), record.getBoss());
		}
		if (resetPeriod == ResetPeriod.MONTHLY) {
			var finalized = monthlyFinalizations.findFinalized(character.getId(), start).filter(snapshot -> !snapshot.recordDate().isAfter(cutoff));
			if (finalized.isPresent()) {
				records.clear(); bosses.clear();
				var snapshot = finalized.get();
				for (var row : snapshot.bosses()) {
					var boss = bossMasterRepository.findById(row.bossId())
							.orElseThrow(() -> new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "MONTH_SNAPSHOT_BOSS_MISSING", "확정 보스 누락"));
					bosses.put(boss.getId(), boss);
					records.put(boss.getId(), new SchedulerBossResponse(character.getId(), character.getCharacterName(),
							snapshot.recordDate(), boss.getId(), boss.getBossName(), boss.getDifficulty().name(), boss.getBossImage(),
							boss.getCrystalPrice(), resetPeriod.name(), row.completed(), snapshot.finalizedAt(), boss.getCrystalPrice()));
				}
				if (!clear) for (var manual : bossRecordRepository.findManualMonthly(character.getId(), start, cutoff)) {
					bosses.put(manual.getBoss().getId(), manual.getBoss()); records.put(manual.getBoss().getId(), SchedulerBossResponse.from(manual));
				}
			}
		}
		if (!clear) for (BossPeriodSelection selection : bossPeriodSelectionRepository
				.findByCharacter_IdAndPeriodStartAndResetPeriod(character.getId(), start, resetPeriod)) {
			Long bossId = selection.getBoss().getId();
			if (!selection.isVisible()) {
				records.remove(bossId);
				continue;
			}
			BossMaster boss = selection.getBoss();
			bosses.put(bossId, boss);
			records.put(bossId, new SchedulerBossResponse(character.getId(), character.getCharacterName(),
					start, bossId, boss.getBossName(), boss.getDifficulty().name(), boss.getBossImage(),
					boss.getCrystalPrice(), resetPeriod.name(), selection.isCompleted(), null, boss.getCrystalPrice()));
		}
		// 클리어한 보스가 있을 때만 기간 기록·결정 획득 여부를 한 번에 선조회
		Map<Long, BossPeriodEntry> entries = Map.of();
		Set<Long> entriesWithCrystal = Set.of();
		if (records.values().stream().anyMatch(SchedulerBossResponse::isCompleted)) {
			entries = bossPeriodEntryRepository.findByCharacter_IdAndPeriodStart(character.getId(), start).stream()
					.collect(Collectors.toMap(entry -> entry.getBoss().getId(), entry -> entry, (first, second) -> first));
			var legacyIds = entries.values().stream().filter(entry -> !entry.usesSavedCrystalAmount())
					.map(BossPeriodEntry::getId).toList();
			if (!legacyIds.isEmpty()) {
				entriesWithCrystal = new HashSet<>(bossItemAcquisitionRepository.findCrystalEntryIds(legacyIds));
			}
		}
		Map<Long, BossPeriodEntry> periodEntries = entries;
		Set<Long> crystalEntryIds = entriesWithCrystal;
		var snapshotIds = entries.values().stream().filter(BossPeriodEntry::usesSavedCrystalAmount)
				.map(BossPeriodEntry::getId).toList();
		Map<Long, Long> savedAmounts = new HashMap<>();
		if (!snapshotIds.isEmpty()) {
			bossItemAcquisitionRepository.findByPeriodEntry_IdInAndBossDropItem_ItemKindOrderByIdAsc(snapshotIds, BossItemKind.CRYSTAL)
					.forEach(item -> savedAmounts.putIfAbsent(item.getPeriodEntry().getId(),
							java.util.Objects.requireNonNullElse(item.getMesoAmount(), 0L)));
		}
		return records.values().stream()
				.filter(record -> !clear || record.isCompleted())
				.map(record -> new SchedulerBossResponse(record.characterId(), record.characterName(), record.recordDate(),
						record.bossId(), record.bossName(), record.difficulty(), record.bossImage(), record.crystalPrice(),
						record.resetPeriod(), record.isCompleted(), record.syncedAt(), record.acquiredCrystalMeso(),
						bosses.get(record.bossId()).getSeasonNumber()))
				.map(record -> record.withAcquiredCrystalMeso(clear && incomeService != null
						&& (bosses.get(record.bossId()).getSeasonNumber() != null || periodEntries.get(record.bossId()) == null)
						? incomeService.income(character.getId(), bosses.get(record.bossId()), start, periodEntries.get(record.bossId()), record.isCompleted())
						: acquiredCrystalMeso(record, bosses.get(record.bossId()), periodEntries.get(record.bossId()), crystalEntryIds, savedAmounts)))
				.sorted(Comparator.comparingInt((SchedulerBossResponse record) -> bosses.get(record.bossId()).getSortOrder())
					.thenComparing(SchedulerBossResponse::bossId))
				.toList();
	}

	/** 미처치는 0, 처치는 결정 가격 / 인원수, 결정 미획득이면 0. 기록이 없으면 1인 기준 결정 가격. */
	private Long acquiredCrystalMeso(
			SchedulerBossResponse record, BossMaster boss, BossPeriodEntry entry, Set<Long> crystalEntryIds, Map<Long, Long> savedAmounts) {
		if (!record.isCompleted()) {
			return 0L;
		}
		if (entry == null) {
			return boss.getCrystalPrice();
		}
		if (entry.usesSavedCrystalAmount()) {
			return savedAmounts.getOrDefault(entry.getId(), 0L);
		}
		// 이전 기록은 기존 가격 계산을 유지한다.
		return crystalEntryIds.contains(entry.getId())
				? entry.effectiveCrystalPrice(boss.getCrystalPrice()) / entry.getPartySize()
				: 0L;
	}

	/** 통계용: 해당 기간의 보스 목록(카드와 동일 규칙, 결정 금액 `acquiredCrystalMeso` 포함) */
	@Transactional(readOnly = true)
	public List<SchedulerBossResponse> getPeriodBosses(MapleCharacter character, LocalDate periodStart, ResetPeriod resetPeriod) {
		return bossResponsesForPeriod(character, periodStart, resetPeriod);
	}

	private LocalDate periodStart(LocalDate date, ResetPeriod resetPeriod) {
		return resetPeriod == ResetPeriod.WEEKLY ? weekStartDate(date) : date.withDayOfMonth(1);
	}
}
