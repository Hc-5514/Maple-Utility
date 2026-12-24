package com.maple.utility.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.util.ReflectionTestUtils;

import com.maple.utility.entity.BossDropItem;
import com.maple.utility.entity.BossItemAcquisition;
import com.maple.utility.entity.BossItemKind;
import com.maple.utility.entity.BossMaster;
import com.maple.utility.entity.BossPeriodEntry;
import com.maple.utility.entity.BossPeriodEntry.RewardSource;
import com.maple.utility.entity.SchedulerBossRecord;
import com.maple.utility.service.BossClearPolicy;
import com.maple.utility.service.BossCrystalHistoryService;
import com.maple.utility.service.BossIncomeService;
import com.maple.utility.entity.Difficulty;
import com.maple.utility.entity.MapleCharacter;
import com.maple.utility.entity.OAuthProvider;
import com.maple.utility.entity.ResetPeriod;
import com.maple.utility.entity.User;

import jakarta.persistence.EntityManager;

@DataJpaTest(properties = {"spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop"})
class BossCrystalEntryQueryTest {

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private BossPeriodEntryRepository periodEntryRepository;

	@Autowired
	private BossItemAcquisitionRepository acquisitionRepository;

	@Autowired private CharacterRepository characters;
	@Autowired private BossMasterRepository bosses;
	@Autowired private SchedulerBossRecordRepository bossRecords;
	@Autowired private BossPeriodSelectionRepository selections;
	@Autowired private BossDropItemRepository drops;

	private void configureTimestampDefaults() {
		// Production Flyway owns timestamp defaults; Hibernate's test schema needs the same defaults.
		for (String table : List.of("users", "characters", "boss_master", "boss_drop_items", "boss_period_entries",
				"boss_item_acquisitions", "scheduler_boss_records")) {
			for (String column : List.of("created_at", "updated_at")) {
				entityManager.createNativeQuery("ALTER TABLE " + table + " ALTER COLUMN " + column
						+ " SET DEFAULT CURRENT_TIMESTAMP").executeUpdate();
			}
		}
	}

	@Test
	void findsPeriodEntriesAndCrystalEntryIdsInBulk() {
		configureTimestampDefaults();
		User user = User.create(OAuthProvider.KAKAO, "crystal-user", null, "결정");
		entityManager.persist(user);
		MapleCharacter character = MapleCharacter.create(user, "ocid-a", "꼬농", "엘리시움", "마법사", 294, 0);
		entityManager.persist(character);
		BossMaster withCrystal = boss("스우");
		BossMaster withoutCrystal = boss("윌");
		BossMaster otherPeriod = boss("루시드");
		LocalDate period = LocalDate.parse("2026-10-29");

		BossPeriodEntry checked = BossPeriodEntry.create(character, withCrystal, period, 2);
		BossPeriodEntry unchecked = BossPeriodEntry.create(character, withoutCrystal, period, 1);
		BossPeriodEntry previousWeek = BossPeriodEntry.create(character, otherPeriod, LocalDate.parse("2026-10-22"), 1);
		entityManager.persist(checked);
		entityManager.persist(unchecked);
		entityManager.persist(previousWeek);
		entityManager.persist(BossItemAcquisition.createForPeriod(
				checked, dropItem(withCrystal, "강렬한 힘의 결정", BossItemKind.CRYSTAL), 1, 100L, null));
		// 결정이 아닌 획득만 있는 기록은 결정 획득으로 보지 않음
		entityManager.persist(BossItemAcquisition.createForPeriod(
				unchecked, dropItem(withoutCrystal, "홍옥의 보스 반지 상자", BossItemKind.RANDOM), 1, null, null));
		entityManager.flush();
		entityManager.clear();

		List<BossPeriodEntry> entries = periodEntryRepository.findByCharacter_IdAndPeriodStart(character.getId(), period);

		assertThat(entries).extracting(entry -> entry.getBoss().getBossName()).containsExactlyInAnyOrder("스우", "윌");
		assertThat(acquisitionRepository.findCrystalEntryIds(entries.stream().map(BossPeriodEntry::getId).toList()))
				.containsExactly(checked.getId());
	}

	@Test
	void snapshotsOnlyConfirmedClearsAndRecalculatesOnlyAutomaticEntries() {
		configureTimestampDefaults();
		var user = User.create(OAuthProvider.KAKAO, "auto-crystal", null, "결정");
		entityManager.persist(user);
		var character = MapleCharacter.create(user, "auto-ocid", "자동결정", "엘리시움", "마법사", 294, 0);
		entityManager.persist(character);
		var start = LocalDate.of(2026, 12, 17);
		var previousStart = start.minusWeeks(1);
		var inheritedBoss = eligibleBoss("스우");
		var newClear = eligibleBoss("윌");
		var uncleared = eligibleBoss("더스크");
		var previous = BossPeriodEntry.create(character, inheritedBoss, previousStart, 3);
		entityManager.persist(previous);
		entityManager.persist(BossPeriodEntry.create(character, newClear, previousStart, 4));
		record(character, inheritedBoss, previousStart, true);
		record(character, newClear, previousStart, false);
		record(character, inheritedBoss, start, true);
		record(character, newClear, start, true);
		record(character, uncleared, start, false);

		var service = crystalHistory(mock(SchedulerMonthlyFinalizationRepository.class));
		service.saveForPeriod(character, start, ResetPeriod.WEEKLY);
		var entries = periodEntryRepository.findByCharacter_IdAndPeriodStart(character.getId(), start);
		assertThat(entries).hasSize(2);
		var inherited = periodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(character.getId(),
				inheritedBoss.getId(), start).orElseThrow();
		var firstClear = periodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(character.getId(),
				newClear.getId(), start).orElseThrow();
		assertThat(inherited.getPartySize()).isEqualTo(3);
		assertThat(firstClear.getPartySize()).isEqualTo(1);
		var item = acquisitionRepository.findByPeriodEntry_IdOrderByIdAsc(inherited.getId()).getFirst();
		assertThat(item.getMesoAmount()).isEqualTo(33L);

		previous.save(2, null);
		ReflectionTestUtils.setField(inheritedBoss, "crystalPrice", 500L);
		service.saveForPeriod(character, start, ResetPeriod.WEEKLY);
		entityManager.flush();
		assertThat(acquisitionRepository.findByPeriodEntry_IdOrderByIdAsc(inherited.getId())).singleElement()
				.satisfies(saved -> {
					assertThat(saved.getId()).isEqualTo(item.getId());
					assertThat(saved.getMesoAmount()).isEqualTo(50L);
				});
		assertThat(new BossIncomeService(periodEntryRepository, drops, acquisitionRepository)
				.income(character.getId(), inheritedBoss, start, inherited, true)).isEqualTo(50L);

		inherited.saveSnapshot(1, 100L, RewardSource.MANUAL, LocalDateTime.now());
		acquisitionRepository.delete(item);
		service.saveForPeriod(character, start, ResetPeriod.WEEKLY);
		assertThat(acquisitionRepository.findByPeriodEntry_IdOrderByIdAsc(inherited.getId())).isEmpty();
		assertThat(inherited.getPartySize()).isEqualTo(1);
	}

	@Test
	void appliesPreviousMonthPartyAndTreatsFinalizedClearAsAuthoritative() {
		configureTimestampDefaults();
		var user = User.create(OAuthProvider.KAKAO, "monthly-auto", null, "결정");
		entityManager.persist(user);
		var character = MapleCharacter.create(user, "monthly-ocid", "월간결정", "엘리시움", "마법사", 294, 0);
		entityManager.persist(character);
		var boss = eligibleBoss("검은 마법사");
		ReflectionTestUtils.setField(boss, "resetPeriod", ResetPeriod.MONTHLY);
		var month = LocalDate.of(2026, 12, 1);
		var previous = month.minusMonths(1);
		entityManager.persist(BossPeriodEntry.create(character, boss, previous, 2));
		record(character, boss, month, false);

		var finalization = mock(SchedulerMonthlyFinalizationRepository.class);
		var snapshot = new SchedulerMonthlyFinalizationRepository.BossSnapshot(boss.getId(), true);
		when(finalization.findFinalized(character.getId(), previous)).thenReturn(Optional.of(
				new SchedulerMonthlyFinalizationRepository.FinalSnapshot(month.minusDays(1), LocalDateTime.now(), List.of(snapshot))));
		when(finalization.findFinalized(character.getId(), month)).thenReturn(Optional.of(
				new SchedulerMonthlyFinalizationRepository.FinalSnapshot(month.plusDays(30), LocalDateTime.now(), List.of(snapshot))));

		crystalHistory(finalization).saveForPeriod(character, month, ResetPeriod.MONTHLY);

		var entry = periodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(character.getId(), boss.getId(), month)
				.orElseThrow();
		assertThat(entry.getPartySize()).isEqualTo(2);
		assertThat(acquisitionRepository.findByPeriodEntry_IdOrderByIdAsc(entry.getId())).singleElement()
				.satisfies(saved -> {
					assertThat(saved.getMesoAmount()).isEqualTo(50L);
					assertThat(saved.getPeriodEnd()).isEqualTo(month.plusDays(30));
				});
	}

	private BossCrystalHistoryService crystalHistory(SchedulerMonthlyFinalizationRepository finalization) {
		var policy = mock(BossClearPolicy.class);
		when(policy.usesClears(any(), any())).thenReturn(true);
		return new BossCrystalHistoryService(characters, bosses, bossRecords, finalization, selections,
				periodEntryRepository, drops, acquisitionRepository, policy, Clock.systemUTC());
	}

	private BossMaster eligibleBoss(String name) {
		var boss = boss(name);
		ReflectionTestUtils.setField(boss, "crystalPrice", 101L);
		ReflectionTestUtils.setField(boss, "maxPartySize", 6);
		ReflectionTestUtils.setField(boss, "active", true);
		var crystal = dropItem(boss, "강렬한 힘의 결정", BossItemKind.CRYSTAL);
		ReflectionTestUtils.setField(crystal, "active", true);
		return boss;
	}

	private void record(MapleCharacter character, BossMaster boss, LocalDate date, boolean cleared) {
		entityManager.persist(SchedulerBossRecord.create(character, boss, date, boss.getResetPeriod(), cleared, LocalDateTime.now()));
	}

	private BossMaster boss(String bossName) {
		BossMaster boss = BeanUtils.instantiateClass(BossMaster.class);
		ReflectionTestUtils.setField(boss, "bossName", bossName);
		ReflectionTestUtils.setField(boss, "difficulty", Difficulty.HARD);
		ReflectionTestUtils.setField(boss, "resetPeriod", ResetPeriod.WEEKLY);
		entityManager.persist(boss);
		return boss;
	}

	private BossDropItem dropItem(BossMaster boss, String itemName, BossItemKind itemKind) {
		BossDropItem item = BeanUtils.instantiateClass(BossDropItem.class);
		ReflectionTestUtils.setField(item, "boss", boss);
		ReflectionTestUtils.setField(item, "itemName", itemName);
		ReflectionTestUtils.setField(item, "itemKind", itemKind);
		ReflectionTestUtils.setField(item, "defaultQuantity", 1);
		entityManager.persist(item);
		return item;
	}
}
