package com.maple.utility;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.DriverManager;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.context.WebApplicationContext;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.maple.utility.entity.ResetPeriod;
import com.maple.utility.repository.CharacterRepository;
import com.maple.utility.security.JwtTokenProvider;
import com.maple.utility.security.JwtAuthentication;
import com.maple.utility.security.NexonOpenApiClient;
import com.maple.utility.service.BossCrystalHistoryService;
import com.maple.utility.security.RefreshTokenRedisService;

@EnabledIfEnvironmentVariable(named = "FLYWAY_TEST_URL", matches = ".+")
@SpringBootTest(properties = {
		"JWT_SECRET=admin-reward-test-secret-for-isolated-integration",
		"KAKAO_CLIENT_ID=test-kakao", "KAKAO_CLIENT_SECRET=test-kakao-secret",
		"KAKAO_REDIRECT_URI=http://localhost/oauth/callback",
		"NEXON_API_KEY_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
		"APP_CORS_ALLOWED_ORIGINS=http://localhost:3000",
		"spring.jpa.hibernate.ddl-auto=none", "spring.flyway.enabled=true",
		"spring.datasource.hikari.connection-init-sql=SET TIME ZONE 'Asia/Seoul'",
		"management.health.redis.enabled=false"
})
class AdminBossRewardPostgresTest {
	private static final String SCHEMA = "admin458_" + UUID.randomUUID().toString().replace("-", "");
	private static final String API = "/api/v1/admin/boss-rewards";
	private static final LocalDate WEEK = LocalDate.now(ZoneId.of("Asia/Seoul"))
			.with(TemporalAdjusters.previousOrSame(DayOfWeek.THURSDAY));

	@DynamicPropertySource
	static void database(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", () -> System.getenv("FLYWAY_TEST_URL") + "?currentSchema=" + SCHEMA);
		registry.add("spring.datasource.username", () -> System.getenv("FLYWAY_TEST_USER"));
		registry.add("spring.datasource.password", () -> System.getenv("FLYWAY_TEST_PASSWORD"));
		registry.add("spring.flyway.schemas", () -> SCHEMA);
		registry.add("spring.flyway.default-schema", () -> SCHEMA);
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
	}

	@AfterAll
	static void cleanupSchema() throws Exception {
		try (var connection = DriverManager.getConnection(System.getenv("FLYWAY_TEST_URL"),
				System.getenv("FLYWAY_TEST_USER"), System.getenv("FLYWAY_TEST_PASSWORD"));
				var statement = connection.createStatement()) {
			statement.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
		}
	}

	@Autowired WebApplicationContext web;
	@Autowired JdbcTemplate jdbc;
	@Autowired JwtTokenProvider tokens;
	@Autowired BossCrystalHistoryService automaticHistory;
	@Autowired CharacterRepository characters;
	@Autowired PlatformTransactionManager transactionManager;
	@MockitoBean NexonOpenApiClient nexon;
	@MockitoBean RefreshTokenRedisService redis;
	@MockitoBean(name = "syncExecutor") java.util.concurrent.Executor executor;
	@MockitoBean(name = "cacheManager") CacheManager caches;
	private final ObjectMapper json = new ObjectMapper();
	private MockMvc mvc;
	private long admin, first, second, unfavorite, foreign, boss, crystal, reward;
	private String token;

	@BeforeEach
	void setUp() {
		jdbc.execute("TRUNCATE users CASCADE");
		when(caches.getCacheNames()).thenReturn(List.of());
		mvc = MockMvcBuilders.webAppContextSetup(web).apply(springSecurity()).build();
		admin = user("administrator");
		long other = user("other");
		jdbc.update("INSERT INTO admin_accounts(user_id) VALUES (?)", admin);
		first = character(admin, "first", true);
		second = character(admin, "second", true);
		unfavorite = character(admin, "unfavorite", false);
		foreign = character(other, "foreign", true);
		boss = jdbc.queryForObject("SELECT id FROM boss_master WHERE boss_name='스우' AND difficulty='HARD'", Long.class);
		crystal = jdbc.queryForObject("SELECT id FROM boss_drop_items WHERE boss_id=? AND item_kind='CRYSTAL' AND is_active", Long.class, boss);
		reward = jdbc.queryForObject("SELECT id FROM boss_drop_items WHERE boss_id=? AND item_name='스우로이드' AND is_active", Long.class, boss);
		for (long character : List.of(first, second, unfavorite, foreign)) clear(character, true);
		token = tokens.createAccessToken(admin).value();
	}

	@Test
	void revokingDatabaseMembershipRejectsTheSameAccessToken() throws Exception {
		assertThat(getJson("/api/v1/auth/me").path("isAdmin").asBoolean()).isTrue();
		jdbc.update("DELETE FROM admin_accounts WHERE user_id=?", admin);
		assertThat(getJson("/api/v1/auth/me").path("isAdmin").asBoolean()).isFalse();
		mvc.perform(get(API).header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
	}

	@Test
	void onlyTheCurrentOwnersFavoriteCharactersAreListed() throws Exception {
		JsonNode result = getJson(API + "/characters");
		List<Long> actual = new ArrayList<>();
		result.forEach(node -> actual.add(node.path("id").asLong()));
		assertThat(actual).containsExactly(first, second);
		for (long rejected : List.of(unfavorite, foreign)) {
			mvc.perform(get(API + "/options").header("Authorization", "Bearer " + token)
					.param("characterId", String.valueOf(rejected)).param("periodStart", WEEK.toString())
					.param("resetPeriod", "WEEKLY")).andExpect(status().isForbidden());
		}
	}

	@Test
	void manualCompletionDoesNotMakeABossAvailable() throws Exception {
		jdbc.update("UPDATE scheduler_boss_records SET synced_at=NULL WHERE character_id=?", first);
		assertThat(options(first)).isEmpty();
		postBatch(List.of(insert(first, crystal, null)), List.of(), 400);
		assertThat(count()).isZero();
	}

	@Test
	void addingMultipleCharactersStoresAllItemsAndDividesCrystalByPartySize() throws Exception {
		postBatch(List.of(insert(first, crystal, null), insert(second, reward, null)),
				List.of(party(first, 3, null)), 204);
		assertThat(count()).isEqualTo(2);
		long price = jdbc.queryForObject("SELECT crystal_price FROM boss_master WHERE id=?", Long.class, boss);
		assertThat(jdbc.queryForObject("SELECT meso_amount FROM boss_item_acquisitions WHERE character_id=?", Long.class, first))
				.isEqualTo(price / 3);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM boss_item_acquisitions WHERE character_id=? AND boss_drop_item_id=?", Long.class, second, crystal))
				.isZero();
	}

	@Test
	void invalidForeignTargetRollsBackTheWholeBatch() throws Exception {
		postBatch(List.of(insert(first, crystal, null), insert(foreign, reward, null)), List.of(), 403);
		assertThat(count()).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM boss_period_entries", Long.class)).isZero();
	}

	@Test
	void favoriteRemovalAfterReadingRejectsTheWholeSave() throws Exception {
		assertThat(options(first)).hasSize(1);
		jdbc.update("UPDATE characters SET is_favorite=false WHERE id=?", first);
		postBatch(List.of(insert(second, crystal, null), insert(first, reward, null)), List.of(), 403);
		assertThat(count()).isZero();
	}

	@Test
	void staleVersionRejectsTheEntireDeleteBatch() throws Exception {
		postBatch(List.of(insert(first, crystal, null), insert(second, reward, null)), List.of(), 204);
		JsonNode rows = getJson(API).path("content");
		Map<String, Object> valid = deletion(rows.get(0));
		Map<String, Object> stale = deletion(rows.get(1));
		stale.put("version", "stale");
		postBatch(List.of(valid, stale), List.of(), 409);
		assertThat(count()).isEqualTo(2);
	}

	@Test
	void partyOnlyChangesUpdateTheExistingCrystal() throws Exception {
		postBatch(List.of(insert(first, crystal, null)), List.of(), 204);
		String version = getJson(API).path("content").get(0).path("periodVersion").asText();
		postBatch(List.of(), List.of(party(first, 4, version)), 204);
		JsonNode row = getJson(API).path("content").get(0);
		assertThat(row.path("partySize").asInt()).isEqualTo(4);
		assertThat(row.path("mesoAmount").asLong()).isEqualTo(row.path("crystalPrice").asLong() / 4);
	}

	@Test
	void deletedCrystalStaysDeletedAfterAutomaticHistoryRunsAgain() throws Exception {
		postBatch(List.of(insert(first, crystal, null)), List.of(), 204);
		JsonNode row = getJson(API).path("content").get(0);
		postBatch(List.of(deletion(row)), List.of(), 204);
		new TransactionTemplate(transactionManager).executeWithoutResult(status ->
				automaticHistory.saveForPeriod(characters.findById(first).orElseThrow(), WEEK, ResetPeriod.WEEKLY));
		assertThat(count()).isZero();
		assertThat(jdbc.queryForObject("SELECT reward_source FROM boss_period_entries WHERE character_id=?", String.class, first))
				.isEqualTo("MANUAL");
	}

	@Test
	void duplicateTargetsFailWithoutSavingAnyItem() throws Exception {
		postBatch(List.of(insert(first, crystal, null), insert(first, crystal, null)), List.of(), 409);
		assertThat(count()).isZero();
	}

	@Test
	void linkedIdentityOnlyManagesItsCurrentlySelectedDataOwner() throws Exception {
		long other = jdbc.queryForObject("SELECT user_id FROM characters WHERE id=?", Long.class, foreign);
		long context = jdbc.queryForObject("SELECT id FROM data_contexts WHERE owner_user_id=?", Long.class, other);
		jdbc.update("INSERT INTO user_data_contexts(user_id,context_id) VALUES (?,?) ON CONFLICT DO NOTHING", admin, context);
		token = tokens.createAccessToken(new JwtAuthentication(other, admin, context, null)).value();
		JsonNode result = getJson(API + "/characters");
		assertThat(result).hasSize(1);
		assertThat(result.get(0).path("id").asLong()).isEqualTo(foreign);
		postBatch(List.of(insert(first, crystal, null)), List.of(), 403);
		postBatch(List.of(insert(foreign, crystal, null)), List.of(), 204);
		assertThat(jdbc.queryForObject("SELECT character_id FROM boss_item_acquisitions", Long.class)).isEqualTo(foreign);
	}

	@Test
	void finalizedMonthlyCompletionOverridesLaterUncompletedHistory() throws Exception {
		LocalDate month = WEEK.withDayOfMonth(1);
		long monthlyBoss = jdbc.queryForObject("SELECT id FROM boss_master WHERE boss_name='검은 마법사' AND difficulty='HARD'", Long.class);
		jdbc.update("INSERT INTO scheduler_boss_records(character_id,boss_id,record_date,reset_period,is_completed,synced_at) VALUES (?,?,?,'MONTHLY',false,CURRENT_TIMESTAMP)", first, monthlyBoss, month);
		long finalization = jdbc.queryForObject("INSERT INTO scheduler_monthly_finalizations(user_id,character_id,month_start_date,status,finalized_at) VALUES (?,?,?,'FINALIZED',CURRENT_TIMESTAMP) RETURNING id", Long.class, admin, first, month);
		jdbc.update("INSERT INTO scheduler_monthly_boss_snapshots(finalization_id,boss_id,is_completed) VALUES (?,?,true)", finalization, monthlyBoss);
		JsonNode result = getJson(API + "/options?characterId=" + first + "&periodStart=" + month + "&resetPeriod=MONTHLY");
		assertThat(result).hasSize(1);
		assertThat(result.get(0).path("bossId").asLong()).isEqualTo(monthlyBoss);
		assertThat(result.get(0).path("periodEnd").asText()).isEqualTo(month.plusMonths(1).minusDays(1).toString());
	}

	@Test
	void changingQuantityWithinTheSamePeriodPreservesHistoricalAcquiredDate() throws Exception {
		postBatch(List.of(insert(first, reward, null)), List.of(), 204);
		LocalDate historicalDate = WEEK.plusDays(2);
		jdbc.update("UPDATE boss_item_acquisitions SET acquired_date=? WHERE character_id=?", historicalDate, first);
		JsonNode row = getJson(API).path("content").get(0);
		Map<String, Object> change = deletion(row);
		Map<String, Object> target = target(first, reward, row.path("periodVersion").asText());
		target.put("quantity", 2);
		change.put("target", target);
		postBatch(List.of(change), List.of(), 204);
		assertThat(jdbc.queryForObject("SELECT acquired_date FROM boss_item_acquisitions WHERE character_id=?", LocalDate.class, first)).isEqualTo(historicalDate);
		assertThat(jdbc.queryForObject("SELECT quantity FROM boss_item_acquisitions WHERE character_id=?", Integer.class, first)).isEqualTo(2);
	}

	private long user(String name) {
		return jdbc.queryForObject("INSERT INTO users(oauth_provider,oauth_id,nickname) VALUES ('KAKAO',?,?) RETURNING id", Long.class, name, name);
	}

	private long character(long owner, String name, boolean favorite) {
		return jdbc.queryForObject("INSERT INTO characters(user_id,ocid,character_name,is_favorite) VALUES (?,?,?,?) RETURNING id", Long.class, owner, name, name, favorite);
	}

	private void clear(long character, boolean completed) {
		jdbc.update("INSERT INTO scheduler_boss_records(character_id,boss_id,record_date,reset_period,is_completed,synced_at) VALUES (?,?,?,'WEEKLY',?,CURRENT_TIMESTAMP)", character, boss, WEEK, completed);
	}

	private JsonNode getJson(String path) throws Exception {
		return json.readTree(mvc.perform(get(path).header("Authorization", "Bearer " + token))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
	}

	private JsonNode options(long character) throws Exception {
		return getJson(API + "/options?characterId=" + character + "&periodStart=" + WEEK + "&resetPeriod=WEEKLY");
	}

	private Map<String, Object> insert(long character, long item, String periodVersion) {
		return Map.of("target", target(character, item, periodVersion));
	}

	private Map<String, Object> target(long character, long item, String periodVersion) {
		Map<String, Object> target = new LinkedHashMap<>();
		target.put("characterId", character);
		target.put("bossId", boss);
		target.put("periodStart", WEEK.toString());
		target.put("periodVersion", periodVersion);
		target.put("dropItemId", item);
		target.put("quantity", 1);
		return target;
	}

	private Map<String, Object> party(long character, int size, String periodVersion) {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("characterId", character);
		result.put("bossId", boss);
		result.put("periodStart", WEEK.toString());
		result.put("periodVersion", periodVersion);
		result.put("partySize", size);
		return result;
	}

	private Map<String, Object> deletion(JsonNode row) {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("id", row.path("id").asLong());
		result.put("version", row.path("version").asText());
		result.put("originalPeriodVersion", row.path("periodVersion").asText());
		return result;
	}

	private void postBatch(List<Map<String, Object>> changes, List<Map<String, Object>> parties, int expectedStatus) throws Exception {
		mvc.perform(post(API + "/batch").header("Authorization", "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(Map.of("changes", changes, "partySizes", parties))))
				.andExpect(status().is(expectedStatus));
	}

	private long count() {
		return jdbc.queryForObject("SELECT count(*) FROM boss_item_acquisitions", Long.class);
	}
}
