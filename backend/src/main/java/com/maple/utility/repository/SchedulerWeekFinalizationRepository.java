package com.maple.utility.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import com.maple.utility.util.SchedulerPeriodPolicy;

@Repository
public class SchedulerWeekFinalizationRepository {
	public record Target(long id, long userId, long characterId, LocalDate weekStartDate) {
		public LocalDate recordDate() { return weekStartDate.plusDays(6); }
	}

	private static final String RETRYABLE = "status IN ('PENDING', 'RETRY', 'NO_DATA')";
	private static final RowMapper<Target> MAPPER = (rs, row) -> new Target(rs.getLong("id"),
			rs.getLong("user_id"), rs.getLong("character_id"), rs.getDate("week_start_date").toLocalDate());
	private final JdbcTemplate jdbc;
	private com.maple.utility.service.BossClearPolicy clearPolicy;

	@org.springframework.beans.factory.annotation.Autowired
	public void configureClearPolicy(com.maple.utility.service.BossClearPolicy clearPolicy) { this.clearPolicy = clearPolicy; }

	private boolean clearMode(LocalDate today) {
		return clearPolicy != null && clearPolicy.usesClears(SchedulerPeriodPolicy.previousWeekStart(today), com.maple.utility.entity.ResetPeriod.WEEKLY);
	}

	// 기존 확정값을 재수집 성공 전까지 유지하고 전환 대상만 재시도.
	private String eligible(boolean clearMode, String prefix) {
		String p = prefix;
		String pending = p + "status IN ('PENDING', 'RETRY', 'NO_DATA')";
		return clearMode ? "(" + pending + " OR (" + p + "status='FINALIZED' AND NOT " + p + "clear_records_refetched))" : pending;
	}

	private String ready(boolean clearMode, String p) {
		return "(" + p + "last_attempt_at IS NULL OR " + p + "last_attempt_at < ?"
				+ (clearMode ? " OR (" + p + "status='FINALIZED' AND NOT " + p + "clear_records_refetched AND " + p + "last_error IS NULL)" : "") + ")";
	}

	public SchedulerWeekFinalizationRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

	public void seed(Long userId, LocalDate weekStart) {
		jdbc.update("""
				INSERT INTO scheduler_week_finalizations (user_id, character_id, week_start_date)
				SELECT user_id, id, ? FROM characters WHERE user_id = ? AND is_favorite = true
				ON CONFLICT (character_id, week_start_date) DO NOTHING
				""", weekStart, userId);
	}

	public void expire(LocalDate today, LocalDateTime now) {
		jdbc.update("UPDATE scheduler_week_finalizations SET status = 'EXPIRED', last_error = 'RECENT_WEEK_SCOPE_EXPIRED', updated_at = ? "
				+ "WHERE " + RETRYABLE + " AND week_start_date < ?", now, SchedulerPeriodPolicy.previousWeekStart(today));
	}

	public List<Target> due(Long userId, LocalDate today) {
		boolean mode = clearMode(today);
		return jdbc.query("SELECT * FROM scheduler_week_finalizations WHERE user_id = ? AND " + eligible(mode, "")
				+ " AND week_start_date = ? AND " + ready(mode, "") + " ORDER BY character_id",
				MAPPER, userId, SchedulerPeriodPolicy.previousWeekStart(today), today.atStartOfDay());
	}

	public Optional<Target> lockDue(long id, LocalDate today) {
		boolean mode = clearMode(today);
		return jdbc.query("SELECT * FROM scheduler_week_finalizations WHERE id = ? AND " + eligible(mode, "")
				+ " AND week_start_date = ? AND " + ready(mode, "") + " FOR UPDATE", MAPPER,
				id, SchedulerPeriodPolicy.previousWeekStart(today), today.atStartOfDay()).stream().findFirst();
	}

	public boolean hasDueOrUnseeded(Long userId, LocalDate today) {
		boolean mode = clearMode(today);
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (
				  SELECT 1 FROM characters c
				  LEFT JOIN scheduler_week_finalizations f
				    ON f.character_id = c.id AND f.week_start_date = ?
				  WHERE c.user_id = ? AND c.is_favorite = true
				    AND (f.id IS NULL OR (
				""" + eligible(mode, "f.") + " AND " + ready(mode, "f.") + ")))",
				Boolean.class, SchedulerPeriodPolicy.previousWeekStart(today), userId, today.atStartOfDay()));
	}

	public void finish(long id, boolean hasData, LocalDateTime now) {
		if (clearMode(now.toLocalDate())) {
			jdbc.update("UPDATE scheduler_week_finalizations SET status = CASE WHEN ? THEN 'FINALIZED' WHEN status='FINALIZED' THEN status ELSE 'NO_DATA' END, "
					+ "attempts=attempts+1, last_error=?, last_attempt_at=?, finalized_at=CASE WHEN ? THEN ? ELSE finalized_at END, "
					+ "clear_records_refetched=CASE WHEN ? THEN TRUE ELSE clear_records_refetched END, updated_at=? WHERE id=? AND " + eligible(true, ""),
					hasData, hasData ? null : "NEXON_SCHEDULER_NO_DATA", now, hasData, now, hasData, now, id);
			return;
		}
		jdbc.update("UPDATE scheduler_week_finalizations SET status = ?, attempts = attempts + 1, last_error = ?, "
				+ "last_attempt_at = ?, finalized_at = ?, updated_at = ? WHERE id = ? AND " + RETRYABLE,
				hasData ? "FINALIZED" : "NO_DATA", hasData ? null : "NEXON_SCHEDULER_NO_DATA",
				now, hasData ? now : null, now, id);
	}

	public void retry(long id, String error, boolean attempted, LocalDateTime now) {
		if (clearMode(now.toLocalDate())) {
			jdbc.update("UPDATE scheduler_week_finalizations SET status=CASE WHEN status='FINALIZED' THEN status ELSE 'RETRY' END, "
					+ "attempts=attempts+?, last_error=?, last_attempt_at=?, updated_at=? WHERE id=? AND " + eligible(true, ""),
					attempted ? 1 : 0, error, now, now, id);
			return;
		}
		jdbc.update("UPDATE scheduler_week_finalizations SET status = 'RETRY', attempts = attempts + ?, "
				+ "last_error = ?, last_attempt_at = ?, updated_at = ? WHERE id = ? AND " + RETRYABLE,
				attempted ? 1 : 0, error, now, now, id);
	}
}
