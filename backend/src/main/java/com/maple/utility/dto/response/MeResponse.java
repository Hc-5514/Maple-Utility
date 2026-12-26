package com.maple.utility.dto.response;

import com.maple.utility.entity.OAuthProvider;
import com.maple.utility.entity.User;

public record MeResponse(
		Long id,
		OAuthProvider oauthProvider,
		String nickname,
		String email,
		boolean isAdmin
) {
	public MeResponse(Long id, OAuthProvider oauthProvider, String nickname, String email) {
		this(id, oauthProvider, nickname, email, false);
	}

	public MeResponse withAdmin(boolean admin) {
		return new MeResponse(id, oauthProvider, nickname, email, admin);
	}

	public static MeResponse from(User user) {
		return new MeResponse(user.getId(), user.getOauthProvider(), user.getNickname(), user.getEmail(), false);
	}
}
