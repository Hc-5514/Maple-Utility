package com.maple.utility.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.maple.utility.dto.request.BossItemAcquisitionCreateRequest;
import com.maple.utility.dto.request.BossPeriodSaveRequest;
import com.maple.utility.dto.response.BossDropItemAcquisitionStatusResponse;
import com.maple.utility.dto.response.BossDropItemResponse;
import com.maple.utility.dto.response.BossItemAcquisitionResponse;
import com.maple.utility.entity.BossDropItem;
import com.maple.utility.entity.BossItemAcquisition;
import com.maple.utility.entity.BossMaster;
import com.maple.utility.entity.BossItemKind;
import com.maple.utility.entity.BossPeriodEntry;
import com.maple.utility.entity.Difficulty;
import com.maple.utility.entity.DropRateTier;
import com.maple.utility.entity.MapleCharacter;
import com.maple.utility.entity.OAuthProvider;
import com.maple.utility.entity.ResetPeriod;
import com.maple.utility.entity.User;
import com.maple.utility.exception.ApiException;
import com.maple.utility.repository.BossDropItemRepository;
import com.maple.utility.repository.BossItemAcquisitionRepository;
import com.maple.utility.repository.BossMasterRepository;
import com.maple.utility.repository.BossPeriodEntryRepository;
import com.maple.utility.repository.CharacterRepository;

@ExtendWith(MockitoExtension.class)
class BossDropServiceTest {

	@Mock
	private BossMasterRepository bossMasterRepository;

	@Mock
	private BossDropItemRepository bossDropItemRepository;

	@Mock
	private BossItemAcquisitionRepository bossItemAcquisitionRepository;

	@Mock
	private CharacterRepository characterRepository;

	@Mock
	private BossPeriodEntryRepository bossPeriodEntryRepository;

	private BossDropService bossDropService;

	@BeforeEach
	void setUp() {
		bossDropService = new BossDropService(
				bossMasterRepository,
				bossDropItemRepository,
				bossItemAcquisitionRepository,
				characterRepository,
				bossPeriodEntryRepository
		);
	}

	@Test
	void getDropItemsReturnsBossDropItems() {
		BossMaster boss = boss(20L);
		BossDropItem dropItem = dropItem(100L, boss, "아케인셰이드 무기 상자");
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L)).thenReturn(List.of(dropItem));

		List<BossDropItemResponse> response = bossDropService.getDropItems(20L);

		assertThat(response).hasSize(1);
		assertThat(response.get(0).id()).isEqualTo(100L);
		assertThat(response.get(0).bossId()).isEqualTo(20L);
		assertThat(response.get(0).itemName()).isEqualTo("아케인셰이드 무기 상자");
	}

	@Test
	void getAcquisitionStatusReturnsDropItemsWithAcquisitions() {
		User user = user();
		MapleCharacter character = character(user);
		BossMaster boss = boss(20L);
		BossDropItem firstDropItem = dropItem(100L, boss, "아케인셰이드 무기 상자");
		BossDropItem secondDropItem = dropItem(101L, boss, "루즈 컨트롤 머신 마크");
		BossItemAcquisition acquisition = acquisition(1000L, character, firstDropItem, LocalDate.parse("2026-07-14"));

		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L)).thenReturn(List.of(firstDropItem, secondDropItem));
		when(bossItemAcquisitionRepository.findByCharacter_IdAndBossDropItem_IdInOrderByAcquiredDateDescIdDesc(10L, List.of(100L, 101L)))
				.thenReturn(List.of(acquisition));

		List<BossDropItemAcquisitionStatusResponse> response = bossDropService.getAcquisitionStatus(1L, 20L, 10L);

		assertThat(response).hasSize(2);
		assertThat(response.get(0).acquired()).isTrue();
		assertThat(response.get(0).acquisitions()).extracting(BossItemAcquisitionResponse::id).containsExactly(1000L);
		assertThat(response.get(1).acquired()).isFalse();
		assertThat(response.get(1).acquisitions()).isEmpty();
	}

	@Test
	void createAcquisitionSavesBossItemAcquisition() {
		User user = user();
		MapleCharacter character = character(user);
		BossDropItem dropItem = dropItem(100L, boss(20L), "아케인셰이드 무기 상자");
		BossItemAcquisitionCreateRequest request = new BossItemAcquisitionCreateRequest(
				10L,
				100L,
				LocalDate.parse("2026-07-14"),
				"첫 획득"
		);
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossDropItemRepository.findById(100L)).thenReturn(Optional.of(dropItem));
		when(bossItemAcquisitionRepository.save(any(BossItemAcquisition.class))).thenAnswer(invocation -> {
			BossItemAcquisition saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 1000L);
			return saved;
		});

		BossItemAcquisitionResponse response = bossDropService.createAcquisition(1L, request);

		assertThat(response.id()).isEqualTo(1000L);
		assertThat(response.characterId()).isEqualTo(10L);
		assertThat(response.bossDropItemId()).isEqualTo(100L);
		assertThat(response.acquiredDate()).isEqualTo(LocalDate.parse("2026-07-14"));
		assertThat(response.memo()).isEqualTo("첫 획득");
	}

	@Test
	void createAcquisitionRejectsOtherUserCharacter() {
		BossItemAcquisitionCreateRequest request = new BossItemAcquisitionCreateRequest(
				10L,
				100L,
				LocalDate.parse("2026-07-14"),
				null
		);
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> bossDropService.createAcquisition(1L, request))
				.isInstanceOf(ApiException.class)
				.hasMessageContaining("캐릭터 없음");
	}

	@Test
	void deleteAcquisitionDeletesOwnedAcquisition() {
		User user = user();
		MapleCharacter character = character(user);
		BossItemAcquisition acquisition = acquisition(1000L, character, dropItem(100L, boss(20L), "아케인셰이드 무기 상자"), LocalDate.parse("2026-07-14"));
		when(bossItemAcquisitionRepository.findByIdAndCharacter_User_Id(1000L, 1L)).thenReturn(Optional.of(acquisition));

		bossDropService.deleteAcquisition(1L, 1000L);

		verify(bossItemAcquisitionRepository).delete(acquisition);
	}

	@Test
	void deleteAcquisitionRejectsOtherUserAcquisition() {
		when(bossItemAcquisitionRepository.findByIdAndCharacter_User_Id(1000L, 1L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> bossDropService.deleteAcquisition(1L, 1000L))
				.isInstanceOf(ApiException.class)
				.hasMessageContaining("보스 드랍 획득 기록 없음");
	}

	@Test
	void periodRejectsNonThursdayStart() {
		MapleCharacter character = character(user());
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss(20L)));

		assertThatThrownBy(() -> bossDropService.getPeriod(1L, 20L, 10L, LocalDate.parse("2026-10-07")))
				.isInstanceOf(ApiException.class)
				.hasMessageContaining("기간 시작일 오류");
	}

	@Test
	void periodRejectsOtherUserCharacter() {
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> bossDropService.getPeriod(1L, 20L, 10L, LocalDate.parse("2026-10-08")))
				.isInstanceOf(ApiException.class)
				.hasMessageContaining("캐릭터 없음");
	}

	@Test
	void savePeriodFloorsCrystalPrice() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		ReflectionTestUtils.setField(boss, "crystalPrice", 48_900_001L);
		BossDropItem crystal = dropItem(100L, boss, "강렬한 힘의 결정");
		ReflectionTestUtils.setField(crystal, "itemKind", BossItemKind.CRYSTAL);
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L)).thenReturn(List.of(crystal));
		when(bossPeriodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(10L, 20L,
				LocalDate.parse("2026-10-08"))).thenReturn(Optional.empty());
		when(bossPeriodEntryRepository.save(any(BossPeriodEntry.class))).thenAnswer(invocation -> {
			BossPeriodEntry saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 50L);
			return saved;
		});
		BossPeriodSaveRequest request = new BossPeriodSaveRequest(10L, LocalDate.parse("2026-10-08"), 2, null,
				List.of(new BossPeriodSaveRequest.Item(100L, true, 1, null, null)));

		bossDropService.savePeriod(1L, 20L, request);

		verify(bossItemAcquisitionRepository).save(org.mockito.ArgumentMatchers.argThat(
				acquisition -> acquisition.getMesoAmount() == 24_450_000L));
	}

	@Test
	void savePeriodUpdatesExistingAcquisitionWithoutInsert() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		ReflectionTestUtils.setField(boss, "crystalPrice", 48_900_000L);
		BossDropItem crystal = dropItem(100L, boss, "강렬한 힘의 결정");
		ReflectionTestUtils.setField(crystal, "itemKind", BossItemKind.CRYSTAL);
		BossPeriodEntry entry = BossPeriodEntry.create(character, boss, LocalDate.parse("2026-10-08"), 1);
		ReflectionTestUtils.setField(entry, "id", 50L);
		BossItemAcquisition existing = BossItemAcquisition.createForPeriod(entry, crystal, 1, 48_900_000L, null);
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L)).thenReturn(List.of(crystal));
		when(bossPeriodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(10L, 20L,
				LocalDate.parse("2026-10-08"))).thenReturn(Optional.of(entry));
		when(bossItemAcquisitionRepository.findByPeriodEntry_IdOrderByIdAsc(50L)).thenReturn(List.of(existing));
		BossPeriodSaveRequest request = new BossPeriodSaveRequest(10L, LocalDate.parse("2026-10-08"), 2, null,
				List.of(new BossPeriodSaveRequest.Item(100L, true, 1, 1L, null)));

		bossDropService.savePeriod(1L, 20L, request);

		// 클라이언트가 보낸 메소(1)는 무시되고 결정 가격 / 인원수가 저장된다
		assertThat(existing.getMesoAmount()).isEqualTo(24_450_000L);
		verify(bossItemAcquisitionRepository, never()).save(any(BossItemAcquisition.class));
	}

	@Test
	void getPeriodDefaultsCrystalToAcquiredWhenNeverSaved() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		ReflectionTestUtils.setField(boss, "crystalPrice", 48_900_000L);
		BossDropItem crystal = dropItem(100L, boss, "강렬한 힘의 결정");
		ReflectionTestUtils.setField(crystal, "itemKind", BossItemKind.CRYSTAL);
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L)).thenReturn(List.of(crystal));
		when(bossPeriodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(10L, 20L,
				LocalDate.parse("2026-10-08"))).thenReturn(Optional.empty());

		var response = bossDropService.getPeriod(1L, 20L, 10L, LocalDate.parse("2026-10-08"));

		assertThat(response.items()).singleElement().satisfies(item -> {
			assertThat(item.acquired()).isTrue();
			assertThat(item.mesoAmount()).isEqualTo(48_900_000L);
		});
	}

	@Test
	void savePeriodRejectsPartySizeAboveBossMax() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		ReflectionTestUtils.setField(boss, "maxPartySize", 2);
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		BossPeriodSaveRequest request = new BossPeriodSaveRequest(10L, LocalDate.parse("2026-10-08"), 3, null, List.of());

		assertThatThrownBy(() -> bossDropService.savePeriod(1L, 20L, request))
				.isInstanceOf(ApiException.class)
				.hasMessageContaining("파티 인원 오류");
	}

	@Test
	void getPeriodReturnsMaxPartySizeAndComputedCrystalMeso() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		ReflectionTestUtils.setField(boss, "crystalPrice", 90_000_000L);
		ReflectionTestUtils.setField(boss, "maxPartySize", 3);
		BossDropItem crystal = dropItem(100L, boss, "강렬한 힘의 결정");
		ReflectionTestUtils.setField(crystal, "itemKind", BossItemKind.CRYSTAL);
		BossPeriodEntry entry = BossPeriodEntry.create(character, boss, LocalDate.parse("2026-10-08"), 3);
		ReflectionTestUtils.setField(entry, "id", 50L);
		BossItemAcquisition stale = BossItemAcquisition.createForPeriod(entry, crystal, 1, 1L, null);
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L)).thenReturn(List.of(crystal));
		when(bossPeriodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(10L, 20L,
				LocalDate.parse("2026-10-08"))).thenReturn(Optional.of(entry));
		when(bossItemAcquisitionRepository.findByPeriodEntry_IdOrderByIdAsc(50L)).thenReturn(List.of(stale));

		var response = bossDropService.getPeriod(1L, 20L, 10L, LocalDate.parse("2026-10-08"));

		assertThat(response.maxPartySize()).isEqualTo(3);
		assertThat(response.items()).singleElement()
				.satisfies(item -> assertThat(item.mesoAmount()).isEqualTo(30_000_000L));
	}

	@Test
	void getPeriodOrdersItemsCrystalFixedRandom() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		BossDropItem randomFirst = dropItem(100L, boss, "루즈 컨트롤 머신 마크");
		BossDropItem fixed = dropItem(101L, boss, "미트라의 코어 젬스톤");
		ReflectionTestUtils.setField(fixed, "itemKind", BossItemKind.FIXED);
		BossDropItem randomSecond = dropItem(102L, boss, "홍옥의 보스 반지 상자");
		BossDropItem crystal = dropItem(103L, boss, "강렬한 힘의 결정");
		ReflectionTestUtils.setField(crystal, "itemKind", BossItemKind.CRYSTAL);
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L))
				.thenReturn(List.of(randomFirst, fixed, randomSecond, crystal));
		when(bossPeriodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(10L, 20L,
				LocalDate.parse("2026-10-08"))).thenReturn(Optional.empty());

		var response = bossDropService.getPeriod(1L, 20L, 10L, LocalDate.parse("2026-10-08"));

		assertThat(response.items()).extracting(item -> item.dropItem().id())
				.containsExactly(103L, 101L, 100L, 102L);
	}

	@Test
	void dropItemListsOrderCrystalFixedRandom() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		BossDropItem random = dropItem(100L, boss, "홍옥의 보스 반지 상자");
		BossDropItem crystal = dropItem(101L, boss, "강렬한 힘의 결정");
		ReflectionTestUtils.setField(crystal, "itemKind", BossItemKind.CRYSTAL);
		BossDropItem fixed = dropItem(102L, boss, "미트라의 코어 젬스톤");
		ReflectionTestUtils.setField(fixed, "itemKind", BossItemKind.FIXED);
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L))
				.thenReturn(List.of(random, crystal, fixed));
		when(bossItemAcquisitionRepository.findByCharacter_IdAndBossDropItem_IdInOrderByAcquiredDateDescIdDesc(
				10L, List.of(101L, 102L, 100L))).thenReturn(List.of());

		assertThat(bossDropService.getDropItems(20L)).extracting(BossDropItemResponse::id)
				.containsExactly(101L, 102L, 100L);
		assertThat(bossDropService.getAcquisitionStatus(1L, 20L, 10L))
				.extracting(status -> status.dropItem().id())
				.containsExactly(101L, 102L, 100L);
	}

	@Test
	void savePeriodUsesEditedCrystalPriceAndStoresOverride() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		ReflectionTestUtils.setField(boss, "crystalPrice", 48_900_000L);
		BossDropItem crystal = dropItem(100L, boss, "강렬한 힘의 결정");
		ReflectionTestUtils.setField(crystal, "itemKind", BossItemKind.CRYSTAL);
		java.util.concurrent.atomic.AtomicReference<BossPeriodEntry> saved = new java.util.concurrent.atomic.AtomicReference<>();
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L)).thenReturn(List.of(crystal));
		when(bossPeriodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(10L, 20L,
				LocalDate.parse("2026-10-08"))).thenReturn(Optional.empty());
		when(bossPeriodEntryRepository.save(any(BossPeriodEntry.class))).thenAnswer(invocation -> {
			BossPeriodEntry entry = invocation.getArgument(0);
			ReflectionTestUtils.setField(entry, "id", 50L);
			saved.set(entry);
			return entry;
		});
		BossPeriodSaveRequest request = new BossPeriodSaveRequest(10L, LocalDate.parse("2026-10-08"), 3, 30_000_000L,
				List.of(new BossPeriodSaveRequest.Item(100L, true, 1, null, null)));

		var response = bossDropService.savePeriod(1L, 20L, request);

		assertThat(saved.get().getCrystalPrice()).isEqualTo(30_000_000L);
		verify(bossItemAcquisitionRepository).save(org.mockito.ArgumentMatchers.argThat(
				acquisition -> acquisition.getMesoAmount() == 10_000_000L));
		assertThat(response.crystalPrice()).isEqualTo(30_000_000L);
		assertThat(response.items()).singleElement()
				.satisfies(item -> assertThat(item.mesoAmount()).isEqualTo(10_000_000L));
	}

	@Test
	void savePeriodSnapshotsBaseCrystalPrice() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		ReflectionTestUtils.setField(boss, "crystalPrice", 48_900_000L);
		BossDropItem crystal = dropItem(100L, boss, "강렬한 힘의 결정");
		ReflectionTestUtils.setField(crystal, "itemKind", BossItemKind.CRYSTAL);
		BossPeriodEntry entry = BossPeriodEntry.create(character, boss, LocalDate.parse("2026-10-08"), 1);
		ReflectionTestUtils.setField(entry, "id", 50L);
		entry.save(1, 30_000_000L);
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L)).thenReturn(List.of(crystal));
		when(bossPeriodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(10L, 20L,
				LocalDate.parse("2026-10-08"))).thenReturn(Optional.of(entry));
		BossPeriodSaveRequest request = new BossPeriodSaveRequest(10L, LocalDate.parse("2026-10-08"), 2, 48_900_000L,
				List.of(new BossPeriodSaveRequest.Item(100L, true, 1, null, null)));

		var response = bossDropService.savePeriod(1L, 20L, request);

		// 기본 가격도 저장 시점의 값으로 확정
		assertThat(entry.getCrystalPrice()).isEqualTo(48_900_000L);
		assertThat(response.crystalPrice()).isEqualTo(48_900_000L);
		assertThat(response.items()).singleElement()
				.satisfies(item -> assertThat(item.mesoAmount()).isEqualTo(24_450_000L));
	}

	@Test
	void savePeriodWithoutCrystalPriceKeepsBasePrice() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		ReflectionTestUtils.setField(boss, "crystalPrice", 48_900_000L);
		BossPeriodEntry entry = BossPeriodEntry.create(character, boss, LocalDate.parse("2026-10-08"), 1);
		ReflectionTestUtils.setField(entry, "id", 50L);
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossPeriodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(10L, 20L,
				LocalDate.parse("2026-10-08"))).thenReturn(Optional.of(entry));
		BossPeriodSaveRequest request = new BossPeriodSaveRequest(10L, LocalDate.parse("2026-10-08"), 1, null, List.of());

		var response = bossDropService.savePeriod(1L, 20L, request);

		assertThat(entry.getCrystalPrice()).isEqualTo(48_900_000L);
		assertThat(response.crystalPrice()).isEqualTo(48_900_000L);
	}

	@Test
	void getPeriodReturnsEditedCrystalPriceAndMeso() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		ReflectionTestUtils.setField(boss, "crystalPrice", 0L);
		BossDropItem crystal = dropItem(100L, boss, "강렬한 힘의 결정");
		ReflectionTestUtils.setField(crystal, "itemKind", BossItemKind.CRYSTAL);
		BossPeriodEntry entry = BossPeriodEntry.create(character, boss, LocalDate.parse("2026-10-08"), 2);
		ReflectionTestUtils.setField(entry, "id", 50L);
		entry.save(2, 30_000_000L);
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L)).thenReturn(List.of(crystal));
		when(bossPeriodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(10L, 20L,
				LocalDate.parse("2026-10-08"))).thenReturn(Optional.of(entry));

		var response = bossDropService.getPeriod(1L, 20L, 10L, LocalDate.parse("2026-10-08"));

		// 가격 미확인(0) 보스도 수정한 가격으로 계산
		assertThat(response.crystalPrice()).isEqualTo(30_000_000L);
		assertThat(response.items()).singleElement()
				.satisfies(item -> assertThat(item.mesoAmount()).isEqualTo(15_000_000L));
	}

	@Test
	void savePeriodStoresDetailItemOfSelectedBoxAndDropsItWhenUnchecked() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		BossDropItem ringBox = dropItem(100L, boss, "홍옥의 보스 반지 상자");
		BossDropItem accessoryBox = dropItem(101L, boss, "혼돈의 칠흑 장신구 상자");
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L)).thenReturn(List.of(ringBox, accessoryBox));
		when(bossPeriodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(10L, 20L,
				LocalDate.parse("2026-10-08"))).thenReturn(Optional.empty());
		when(bossPeriodEntryRepository.save(any(BossPeriodEntry.class))).thenAnswer(invocation -> {
			BossPeriodEntry saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 50L);
			return saved;
		});
		BossPeriodSaveRequest request = new BossPeriodSaveRequest(10L, LocalDate.parse("2026-10-08"), 1, null, List.of(
				new BossPeriodSaveRequest.Item(100L, true, 1, null, " 컨티뉴어스링 Lv4 "),
				new BossPeriodSaveRequest.Item(101L, false, 1, null, "마력이 깃든 안대")));

		bossDropService.savePeriod(1L, 20L, request);

		verify(bossItemAcquisitionRepository).save(org.mockito.ArgumentMatchers.argThat(
				acquisition -> "컨티뉴어스링 Lv4".equals(acquisition.getDetailItem())));
		verify(bossItemAcquisitionRepository, org.mockito.Mockito.times(1)).save(any(BossItemAcquisition.class));
	}

	@Test
	void savePeriodRejectsDetailItemOutsideOptionsOrForItemsWithoutOptions() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		BossDropItem ringBox = dropItem(100L, boss, "홍옥의 보스 반지 상자");
		BossDropItem plain = dropItem(101L, boss, "앱솔랩스 무기 상자");
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L)).thenReturn(List.of(ringBox, plain));
		LocalDate start = LocalDate.parse("2026-10-08");

		assertThatThrownBy(() -> bossDropService.savePeriod(1L, 20L, new BossPeriodSaveRequest(10L, start, 1, null,
				List.of(new BossPeriodSaveRequest.Item(100L, true, 1, null, "마력이 깃든 안대")))))
				.isInstanceOf(ApiException.class)
				.hasMessageContaining("상세 획득 아이템 오류");
		assertThatThrownBy(() -> bossDropService.savePeriod(1L, 20L, new BossPeriodSaveRequest(10L, start, 1, null,
				List.of(new BossPeriodSaveRequest.Item(101L, true, 1, null, "기타")))))
				.isInstanceOf(ApiException.class)
				.hasMessageContaining("상세 획득 아이템 오류");
	}

	@Test
	void getPeriodReturnsDetailOptionsAndSavedDetailItem() {
		MapleCharacter character = character(user());
		BossMaster boss = boss(20L);
		BossDropItem accessoryBox = dropItem(100L, boss, "혼돈의 칠흑 장신구 상자");
		BossDropItem plain = dropItem(101L, boss, "앱솔랩스 무기 상자");
		BossPeriodEntry entry = BossPeriodEntry.create(character, boss, LocalDate.parse("2026-10-08"), 1);
		ReflectionTestUtils.setField(entry, "id", 50L);
		BossItemAcquisition saved = BossItemAcquisition.createForPeriod(entry, accessoryBox, 1, null, "몽환의 벨트");
		when(characterRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(character));
		when(bossMasterRepository.findById(20L)).thenReturn(Optional.of(boss));
		when(bossDropItemRepository.findByBossIdAndActiveTrueOrderByIdAsc(20L)).thenReturn(List.of(accessoryBox, plain));
		when(bossPeriodEntryRepository.findByCharacter_IdAndBoss_IdAndPeriodStart(10L, 20L,
				LocalDate.parse("2026-10-08"))).thenReturn(Optional.of(entry));
		when(bossItemAcquisitionRepository.findByPeriodEntry_IdOrderByIdAsc(50L)).thenReturn(List.of(saved));

		var response = bossDropService.getPeriod(1L, 20L, 10L, LocalDate.parse("2026-10-08"));

		assertThat(response.items().get(0).dropItem().detailOptions()).hasSize(7);
		assertThat(response.items().get(0).detailItem()).isEqualTo("몽환의 벨트");
		assertThat(response.items().get(1).dropItem().detailOptions()).isEmpty();
		assertThat(response.items().get(1).detailItem()).isNull();
	}

	private User user() {
		User user = User.create(OAuthProvider.KAKAO, "oauth-id", "user@example.com", "nickname");
		ReflectionTestUtils.setField(user, "id", 1L);
		return user;
	}

	private MapleCharacter character(User user) {
		MapleCharacter character = MapleCharacter.create(user, "ocid", "캐릭터", "스카니아", "히어로", 280, 1);
		ReflectionTestUtils.setField(character, "id", 10L);
		character.toggleFavorite();
		return character;
	}

	private BossMaster boss(Long id) {
		BossMaster boss = newEntity(BossMaster.class);
		ReflectionTestUtils.setField(boss, "id", id);
		ReflectionTestUtils.setField(boss, "bossName", "스우");
		ReflectionTestUtils.setField(boss, "difficulty", Difficulty.HARD);
		ReflectionTestUtils.setField(boss, "resetPeriod", ResetPeriod.WEEKLY);
		ReflectionTestUtils.setField(boss, "sortOrder", 1);
		ReflectionTestUtils.setField(boss, "active", true);
		return boss;
	}

	private BossDropItem dropItem(Long id, BossMaster boss, String itemName) {
		BossDropItem dropItem = newEntity(BossDropItem.class);
		ReflectionTestUtils.setField(dropItem, "id", id);
		ReflectionTestUtils.setField(dropItem, "boss", boss);
		ReflectionTestUtils.setField(dropItem, "itemName", itemName);
		ReflectionTestUtils.setField(dropItem, "itemImage", "https://example.com/item.png");
		ReflectionTestUtils.setField(dropItem, "itemDescription", "드랍 아이템");
		ReflectionTestUtils.setField(dropItem, "dropRateTier", DropRateTier.LOW);
		ReflectionTestUtils.setField(dropItem, "itemKind", BossItemKind.RANDOM);
		ReflectionTestUtils.setField(dropItem, "defaultQuantity", 1);
		return dropItem;
	}

	private BossItemAcquisition acquisition(
			Long id,
			MapleCharacter character,
			BossDropItem dropItem,
			LocalDate acquiredDate
	) {
		BossItemAcquisition acquisition = BossItemAcquisition.create(character, dropItem, acquiredDate, "메모");
		ReflectionTestUtils.setField(acquisition, "id", id);
		return acquisition;
	}

	private <T> T newEntity(Class<T> type) {
		try {
			Constructor<T> constructor = type.getDeclaredConstructor();
			constructor.setAccessible(true);
			return constructor.newInstance();
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException(exception);
		}
	}

	@Test
	void savePeriodEvictsSchedulerCache() throws NoSuchMethodException {
		org.springframework.cache.annotation.CacheEvict evict = BossDropService.class
				.getMethod("savePeriod", Long.class, Long.class, BossPeriodSaveRequest.class)
				.getAnnotation(org.springframework.cache.annotation.CacheEvict.class);

		assertThat(evict).isNotNull();
		assertThat(evict.cacheNames()).containsExactly(com.maple.utility.config.RedisCacheNames.SCHEDULER);
		assertThat(evict.allEntries()).isTrue();
	}
}
