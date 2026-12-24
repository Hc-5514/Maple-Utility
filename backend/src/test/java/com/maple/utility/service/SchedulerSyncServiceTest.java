package com.maple.utility.service;

import com.maple.utility.exception.ApiException;
import static org.mockito.Mockito.verifyNoInteractions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.lang.reflect.Constructor;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.maple.utility.entity.BossMaster;
import com.maple.utility.entity.Difficulty;
import com.maple.utility.entity.MapleCharacter;
import com.maple.utility.entity.OAuthProvider;
import com.maple.utility.entity.ResetPeriod;
import com.maple.utility.entity.SchedulerBossRecord;
import com.maple.utility.entity.SchedulerDailyRecord;
import com.maple.utility.entity.SchedulerWeeklyRecord;
import com.maple.utility.entity.User;
import com.maple.utility.repository.BossMasterRepository;
import com.maple.utility.repository.SchedulerBossRecordRepository;
import com.maple.utility.repository.SchedulerDailyRecordRepository;
import com.maple.utility.repository.SchedulerWeeklyRecordRepository;
import com.maple.utility.security.NexonOpenApiClient;
import com.maple.utility.security.NexonRequestMode;
import com.maple.utility.security.NexonSchedulerResponse;

@ExtendWith(MockitoExtension.class)
class SchedulerSyncServiceTest {

	private static final Clock CLOCK = Clock.fixed(
			Instant.parse("2026-07-14T12:00:00Z"),
			ZoneId.of("Asia/Seoul")
	);

	@Mock
	private NexonOpenApiClient nexonOpenApiClient;

	@Mock
	private BossMasterRepository bossMasterRepository;

	@Mock
	private SchedulerDailyRecordRepository dailyRecordRepository;

	@Mock
	private SchedulerWeeklyRecordRepository weeklyRecordRepository;

	@Mock
	private SchedulerBossRecordRepository bossRecordRepository;

	@Mock
	private SchedulerSyncLock syncLock;

	private SchedulerSyncService schedulerSyncService;

	@BeforeEach
	void setUp() {
		schedulerSyncService = new SchedulerSyncService(
				nexonOpenApiClient,
				bossMasterRepository,
				dailyRecordRepository,
				weeklyRecordRepository,
				bossRecordRepository,
				CLOCK, syncLock
		);
	}

	@Test
	void syncCharactersCreatesSchedulerRecords() {
		var crystalHistory = org.mockito.Mockito.mock(BossCrystalHistoryService.class);
		schedulerSyncService.configureCrystalHistory(crystalHistory);
		when(syncLock.tryAcquire(1L)).thenReturn(true);
		User user = user();
		MapleCharacter character = character(user);
		BossMaster boss = boss();
		NexonSchedulerResponse response = new NexonSchedulerResponse(
				LocalDate.parse("2026-07-14"),
				List.of(new NexonSchedulerResponse.Daily(LocalDate.parse("2026-07-14"), "일일 퀘스트", 1, 3)),
				List.of(new NexonSchedulerResponse.Weekly(LocalDate.parse("2026-07-09"), "길드 주간 미션", true, 1000)),
				List.of(new NexonSchedulerResponse.Boss(LocalDate.parse("2026-07-14"), "스우", Difficulty.HARD, ResetPeriod.WEEKLY, true))
		);

		when(nexonOpenApiClient.getCharacterScheduler(1L, "ocid", false)).thenReturn(response);
		when(dailyRecordRepository.findByCharacterIdAndRecordDateAndContentName(10L, LocalDate.parse("2026-07-14"), "일일 퀘스트"))
				.thenReturn(Optional.empty());
		when(weeklyRecordRepository.findByCharacterIdAndWeekStartDateAndContentName(10L, LocalDate.parse("2026-07-09"), "길드 주간 미션"))
				.thenReturn(Optional.empty());
		when(bossMasterRepository.findByNameKeyAndDifficulty("스우", Difficulty.HARD)).thenReturn(Optional.of(boss));
		when(bossRecordRepository.findByCharacterIdAndBossIdAndRecordDate(10L, 20L, LocalDate.parse("2026-07-14")))
				.thenReturn(Optional.empty());
		when(dailyRecordRepository.save(any(SchedulerDailyRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(weeklyRecordRepository.save(any(SchedulerWeeklyRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(bossRecordRepository.save(any(SchedulerBossRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));

		schedulerSyncService.syncCharacters(1L, List.of(character));
		var order = org.mockito.Mockito.inOrder(bossRecordRepository, crystalHistory);
		order.verify(bossRecordRepository).save(any(SchedulerBossRecord.class));
		order.verify(crystalHistory).saveForPeriod(character, LocalDate.parse("2026-07-09"), ResetPeriod.WEEKLY);

		ArgumentCaptor<SchedulerDailyRecord> dailyCaptor = ArgumentCaptor.forClass(SchedulerDailyRecord.class);
		ArgumentCaptor<SchedulerWeeklyRecord> weeklyCaptor = ArgumentCaptor.forClass(SchedulerWeeklyRecord.class);
		ArgumentCaptor<SchedulerBossRecord> bossCaptor = ArgumentCaptor.forClass(SchedulerBossRecord.class);
		verify(dailyRecordRepository).save(dailyCaptor.capture());
		verify(weeklyRecordRepository).save(weeklyCaptor.capture());
		verify(bossRecordRepository).save(bossCaptor.capture());
		assertThat(dailyCaptor.getValue().getCompletedCount()).isEqualTo(1);
		assertThat(weeklyCaptor.getValue().isCompleted()).isTrue();
		assertThat(bossCaptor.getValue().getResetPeriod()).isEqualTo(ResetPeriod.WEEKLY);
	}

	@Test
	void syncCharactersMatchesGuardianAngelSlimeByNexonFullName() {
		when(syncLock.tryAcquire(1L)).thenReturn(true);
		MapleCharacter character = character(user());
		BossMaster boss = boss();
		ReflectionTestUtils.setField(boss, "bossName", "가엔슬");
		ReflectionTestUtils.setField(boss, "difficulty", Difficulty.CHAOS);
		NexonSchedulerResponse response = new NexonSchedulerResponse(
				LocalDate.parse("2026-07-14"), List.of(), List.of(),
				List.of(new NexonSchedulerResponse.Boss(
						LocalDate.parse("2026-07-14"), "가디언 엔젤 슬라임", Difficulty.CHAOS, ResetPeriod.WEEKLY, true))
		);
		when(nexonOpenApiClient.getCharacterScheduler(1L, "ocid", false)).thenReturn(response);
		when(bossMasterRepository.findByNameKeyAndDifficulty("가엔슬", Difficulty.CHAOS)).thenReturn(Optional.of(boss));
		when(bossRecordRepository.findByCharacterIdAndBossIdAndRecordDate(10L, 20L, LocalDate.parse("2026-07-14")))
				.thenReturn(Optional.empty());
		when(bossRecordRepository.save(any(SchedulerBossRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));

		schedulerSyncService.syncCharacters(1L, List.of(character));

		ArgumentCaptor<SchedulerBossRecord> bossCaptor = ArgumentCaptor.forClass(SchedulerBossRecord.class);
		verify(bossRecordRepository).save(bossCaptor.capture());
		assertThat(bossCaptor.getValue().getBoss().getBossName()).isEqualTo("가엔슬");
	}

	@Test
	void syncCharactersMatchesBossNameWithoutSpaceAsCatalogNameWithSpace() {
		when(syncLock.tryAcquire(1L)).thenReturn(true);
		MapleCharacter character = character(user());
		BossMaster boss = boss();
		ReflectionTestUtils.setField(boss, "bossName", "블러디 퀸");
		ReflectionTestUtils.setField(boss, "difficulty", Difficulty.CHAOS);
		NexonSchedulerResponse response = new NexonSchedulerResponse(
				LocalDate.parse("2026-07-14"), List.of(), List.of(),
				List.of(new NexonSchedulerResponse.Boss(
						LocalDate.parse("2026-07-14"), "블러디퀸", Difficulty.CHAOS, ResetPeriod.WEEKLY, false))
		);
		when(nexonOpenApiClient.getCharacterScheduler(1L, "ocid", false)).thenReturn(response);
		when(bossMasterRepository.findByNameKeyAndDifficulty("블러디퀸", Difficulty.CHAOS)).thenReturn(Optional.of(boss));
		when(bossRecordRepository.findByCharacterIdAndBossIdAndRecordDate(10L, 20L, LocalDate.parse("2026-07-14")))
				.thenReturn(Optional.empty());
		when(bossRecordRepository.save(any(SchedulerBossRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));

		schedulerSyncService.syncCharacters(1L, List.of(character));

		ArgumentCaptor<SchedulerBossRecord> bossCaptor = ArgumentCaptor.forClass(SchedulerBossRecord.class);
		verify(bossRecordRepository).save(bossCaptor.capture());
		assertThat(bossCaptor.getValue().getBoss().getBossName()).isEqualTo("블러디 퀸");
	}

	@Test
	void bossNamesIgnoreSpacesAndAliasNexonFullName() {
		assertThat(BossNames.lookupKey("가디언 엔젤 슬라임")).isEqualTo("가엔슬");
		assertThat(BossNames.lookupKey("가디언엔젤슬라임")).isEqualTo("가엔슬");
		assertThat(BossNames.lookupKey("가엔슬")).isEqualTo("가엔슬");
		assertThat(BossNames.lookupKey("블러디퀸")).isEqualTo("블러디퀸");
		assertThat(BossNames.lookupKey("블러디 퀸")).isEqualTo("블러디퀸");
		assertThat(BossNames.lookupKey(" 시즌 보스  메이린 ")).isEqualTo("시즌보스메이린");
		assertThat(BossNames.lookupKey("스우")).isEqualTo("스우");
		assertThat(BossNames.lookupKey(null)).isNull();
	}

	@Test
	void syncCharactersForBatchUsesBatchSchedulerApi() {
		when(syncLock.tryAcquire(1L)).thenReturn(true);
		User user = user();
		MapleCharacter character = character(user);
		NexonSchedulerResponse response = new NexonSchedulerResponse(LocalDate.parse("2026-07-14"), List.of(), List.of(), List.of());
		when(nexonOpenApiClient.getCharacterSchedulerForBatch(1L, "ocid")).thenReturn(response);

		schedulerSyncService.syncCharactersForBatch(1L, List.of(character));

		verify(nexonOpenApiClient).getCharacterSchedulerForBatch(1L, "ocid");
	}

	@Test
	void syncOneCharacterRemovesRecordsNoLongerRegistered() {
		when(syncLock.tryAcquire(1L)).thenReturn(true);
		MapleCharacter character = character(user());
		LocalDate date = LocalDate.parse("2026-07-14");
		LocalDate weekStart = LocalDate.parse("2026-07-09");
		var staleDaily = SchedulerDailyRecord.create(character, date, "해제한 일일 콘텐츠", 0, 1, null);
		var staleWeekly = SchedulerWeeklyRecord.create(character, weekStart, "해제한 주간 콘텐츠", false, null, null);
		var staleBoss = SchedulerBossRecord.create(character, boss(), date, ResetPeriod.WEEKLY, false, null);
		when(nexonOpenApiClient.getCharacterScheduler(1L, "ocid", false))
				.thenReturn(new NexonSchedulerResponse(date, List.of(), List.of(), List.of()));
		when(dailyRecordRepository.findByCharacterIdAndRecordDateOrderByIdAsc(10L, date)).thenReturn(List.of(staleDaily));
		when(weeklyRecordRepository.findByCharacterIdAndWeekStartDateOrderByIdAsc(10L, weekStart)).thenReturn(List.of(staleWeekly));
		when(bossRecordRepository.findByCharacterIdAndRecordDateOrderByBoss_SortOrderAscIdAsc(10L, date)).thenReturn(List.of(staleBoss));

		schedulerSyncService.syncOneCharacter(1L, character, false, false);

		verify(dailyRecordRepository).deleteAll(List.of(staleDaily));
		verify(weeklyRecordRepository).deleteAll(List.of(staleWeekly));
		verify(bossRecordRepository).deleteAll(List.of(staleBoss));
	}

	@Test
	void historicalSnapshotUsesWednesdayAndPreviousThursdayOnly() {
		var character = character(user());
		var date = LocalDate.parse("2026-07-08");
		when(syncLock.tryAcquire(1L)).thenReturn(true);
		when(nexonOpenApiClient.getCharacterSchedulerForDate(1L, "ocid", date, NexonRequestMode.BATCH))
				.thenReturn(new NexonSchedulerResponse(date, List.of(), List.of(), List.of()));
		assertThat(schedulerSyncService.syncHistoricalCharacter(1L, character, date)).isTrue();
		verify(dailyRecordRepository).findByCharacterIdAndRecordDateOrderByIdAsc(10L, date);
		verify(weeklyRecordRepository).findByCharacterIdAndWeekStartDateOrderByIdAsc(10L, date.minusDays(6));
		verify(bossRecordRepository).findByCharacterIdAndRecordDateOrderByBoss_SortOrderAscIdAsc(10L, date);
	}

	@Test
	void historicalDateMismatchCannotModifyAnyRecord() {
		when(syncLock.tryAcquire(1L)).thenReturn(true);
		var date = LocalDate.parse("2026-07-08");
		when(nexonOpenApiClient.getCharacterSchedulerForDate(1L, "ocid", date, NexonRequestMode.BATCH))
				.thenReturn(new NexonSchedulerResponse(LocalDate.parse("2026-07-14"), List.of(), List.of(), List.of()));
		assertThatThrownBy(() -> schedulerSyncService.syncHistoricalCharacter(1L, character(user()), date))
				.isInstanceOf(com.maple.utility.exception.ApiException.class);
		verify(dailyRecordRepository, never()).deleteAll(any());
		verify(weeklyRecordRepository, never()).deleteAll(any());
		verify(bossRecordRepository, never()).deleteAll(any());
	}

	@Test
	void noHistoricalDataPreservesExistingRecords() {
		when(syncLock.tryAcquire(1L)).thenReturn(true);
		assertThat(schedulerSyncService.syncHistoricalCharacter(1L, character(user()), LocalDate.parse("2026-07-08"))).isFalse();
		org.mockito.Mockito.verifyNoInteractions(dailyRecordRepository, weeklyRecordRepository, bossRecordRepository);
	}

	@Test
	void historicalDateOutsideWindowNeverCallsNexon() {
		assertThatThrownBy(() -> schedulerSyncService.syncHistoricalCharacter(1L, character(user()), LocalDate.parse("2026-06-24")))
				.isInstanceOf(com.maple.utility.exception.ApiException.class);
		org.mockito.Mockito.verifyNoInteractions(nexonOpenApiClient);
	}

	@Test
	void thursdayRolloverDuringRemoteRequestCannotPersistUnlockedWeek() {
		Clock mutable = org.mockito.Mockito.mock(Clock.class);
		when(mutable.getZone()).thenReturn(ZoneId.of("Asia/Seoul"));
		var instant = new java.util.concurrent.atomic.AtomicReference<>(Instant.parse("2026-10-14T14:59:59Z"));
		when(mutable.instant()).thenAnswer(invocation -> instant.get());
		var service = new SchedulerSyncService(nexonOpenApiClient, bossMasterRepository, dailyRecordRepository,
				weeklyRecordRepository, bossRecordRepository, mutable, syncLock);
		LocalDate date = LocalDate.parse("2026-10-07");
		when(syncLock.tryAcquire(1L)).thenReturn(true);
		when(nexonOpenApiClient.getCharacterSchedulerForDate(1L, "ocid", date, NexonRequestMode.BATCH)).thenAnswer(invocation -> {
			instant.set(Instant.parse("2026-10-14T15:00:00Z"));
			return new NexonSchedulerResponse(date, List.of(), List.of(), List.of());
		});
		assertThatThrownBy(() -> service.syncHistoricalCharacter(1L, character(user()), date))
				.isInstanceOf(ApiException.class).hasMessageContaining("기간 변경");
		verifyNoInteractions(dailyRecordRepository, weeklyRecordRepository, bossRecordRepository);
	}

	@Test
	void olderWeekWithinThirteenDaysIsStillOutsideBusinessScope() {
		assertThatThrownBy(() -> schedulerSyncService.syncHistoricalCharacter(1L, character(user()), LocalDate.parse("2026-07-01")))
				.isInstanceOf(ApiException.class);
		verifyNoInteractions(nexonOpenApiClient);
	}

	@Test
	void liveSyncDoesNotCallNexonWhileHistoricalTransactionOwnsUserLock() {
		assertThatThrownBy(() -> schedulerSyncService.syncOneCharacter(1L, character(user()), false, true))
				.isInstanceOf(com.maple.utility.exception.ApiException.class);
		org.mockito.Mockito.verifyNoInteractions(nexonOpenApiClient);
	}

	private User user() {
		User user = User.create(OAuthProvider.KAKAO, "oauth-id", "user@example.com", "nickname");
		ReflectionTestUtils.setField(user, "id", 1L);
		return user;
	}

	private MapleCharacter character(User user) {
		MapleCharacter character = MapleCharacter.create(user, "ocid", "캐릭터", "스카니아", "히어로", 280, 1);
		ReflectionTestUtils.setField(character, "id", 10L);
		return character;
	}

	private BossMaster boss() {
		BossMaster boss = newBossMaster();
		ReflectionTestUtils.setField(boss, "id", 20L);
		ReflectionTestUtils.setField(boss, "bossName", "스우");
		ReflectionTestUtils.setField(boss, "difficulty", Difficulty.HARD);
		ReflectionTestUtils.setField(boss, "resetPeriod", ResetPeriod.WEEKLY);
		ReflectionTestUtils.setField(boss, "active", true);
		return boss;
	}

	private BossMaster newBossMaster() {
		try {
			Constructor<BossMaster> constructor = BossMaster.class.getDeclaredConstructor();
			constructor.setAccessible(true);
			return constructor.newInstance();
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException(exception);
		}
	}
	@Test
	void currentAndHistoricalSynchronizationPreserveManualMonthlyRecord() {
		var character=character(user()); var boss=boss();
		org.springframework.test.util.ReflectionTestUtils.setField(boss,"resetPeriod",ResetPeriod.MONTHLY);
		var date=LocalDate.of(2026,7,14);
		var manual=SchedulerBossRecord.create(character,boss,date,ResetPeriod.MONTHLY,true,null);
		when(syncLock.tryAcquire(1L)).thenReturn(true);
		when(bossRecordRepository.findByCharacterIdAndRecordDateOrderByBoss_SortOrderAscIdAsc(10L,date)).thenReturn(List.of(manual));
		when(nexonOpenApiClient.getCharacterScheduler(1L,"ocid",false)).thenReturn(new NexonSchedulerResponse(date,List.of(),List.of(),List.of()));
		schedulerSyncService.syncOneCharacter(1L,character,false,false);
		verify(bossRecordRepository).deleteAll(List.of());
		when(bossMasterRepository.findByNameKeyAndDifficulty(BossNames.lookupKey(boss.getBossName()),boss.getDifficulty())).thenReturn(Optional.of(boss));
		when(bossRecordRepository.findByCharacterIdAndBossIdAndRecordDate(10L,boss.getId(),date)).thenReturn(Optional.of(manual));
		when(nexonOpenApiClient.getCharacterScheduler(1L,"ocid",false)).thenReturn(new NexonSchedulerResponse(date,List.of(),List.of(),List.of(
				new NexonSchedulerResponse.Boss(date,boss.getBossName(),boss.getDifficulty(),ResetPeriod.MONTHLY,false))));
		schedulerSyncService.syncOneCharacter(1L,character,false,false);
		assertThat(manual.isCompleted()).isTrue(); assertThat(manual.getSyncedAt()).isNull();
	}

}
