package com.maple.utility.service;

import java.time.LocalDate;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.maple.utility.entity.ResetPeriod;

/** 최초 마이그레이션에 고정된 전환 경계. 시간이 지나도 과거 조회 정책의 변경 방지. */
@Service
public class BossClearPolicy {
	private final JdbcTemplate jdbc;
	private volatile Boundaries boundaries;

	public BossClearPolicy(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public boolean usesClears(LocalDate start, ResetPeriod period) {
		Boundaries fixed = boundaries();
		LocalDate boundary = period == ResetPeriod.WEEKLY ? fixed.weekly() : fixed.monthly();
		return !start.isBefore(boundary);
	}

	private Boundaries boundaries() {
		Boundaries fixed = boundaries;
		if (fixed == null) {
			synchronized (this) {
				fixed = boundaries;
				if (fixed == null) {
					fixed = jdbc.queryForObject("SELECT weekly_start, monthly_start FROM boss_clear_policy WHERE id = 1",
							(rs, row) -> new Boundaries(rs.getDate("weekly_start").toLocalDate(),
									rs.getDate("monthly_start").toLocalDate()));
					if (fixed == null) {
						throw new IllegalStateException("보스 조회 전환 기준 누락");
					}
					boundaries = fixed;
				}
			}
		}
		return fixed;
	}

	private record Boundaries(LocalDate weekly, LocalDate monthly) {
	}
}
