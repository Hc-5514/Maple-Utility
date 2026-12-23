package com.maple.utility.dto.response;

import java.io.Serializable;

import com.maple.utility.entity.BossMaster;

public record BossCandidateResponse(
		Long id,
		String bossName,
		String difficulty,
		String bossImage,
		long crystalPrice,
		String resetPeriod,
		Integer seasonNumber
) implements Serializable {
	public BossCandidateResponse(Long id, String bossName, String difficulty, String bossImage, long crystalPrice, String resetPeriod) {
		this(id, bossName, difficulty, bossImage, crystalPrice, resetPeriod, null);
	}
	public static BossCandidateResponse from(BossMaster boss) {
		return new BossCandidateResponse(
				boss.getId(),
				boss.getBossName(),
				boss.getDifficulty().name(),
				boss.getBossImage(),
				boss.getCrystalPrice(),
				boss.getResetPeriod().name(),
				boss.getSeasonNumber()
		);
	}
}
