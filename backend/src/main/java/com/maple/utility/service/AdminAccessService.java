package com.maple.utility.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.maple.utility.exception.ApiException;

@Service
public class AdminAccessService {
	private final JdbcTemplate jdbc;

	public AdminAccessService(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public boolean isAdmin(Long identityUserId) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
				"SELECT EXISTS (SELECT 1 FROM admin_accounts WHERE user_id = ?)", Boolean.class, identityUserId));
	}

	public void requireAdmin(Long identityUserId) {
		if (!isAdmin(identityUserId)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "ADMIN_REQUIRED", "관리자 권한 필요");
		}
	}

	public void lockAdmin(Long identityUserId) {
		if (jdbc.query("SELECT user_id FROM admin_accounts WHERE user_id = ? FOR SHARE",
				(rs, row) -> rs.getLong(1), identityUserId).isEmpty()) {
			throw new ApiException(HttpStatus.FORBIDDEN, "ADMIN_REQUIRED", "관리자 권한 필요");
		}
	}
}
