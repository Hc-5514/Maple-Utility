package com.maple.utility.dto.response;

import java.io.Serializable;

public record SchedulerCharacterSummaryResponse(
		Long characterId,
		String characterName,
		Integer characterLevel,
		String characterClass,
		String characterImage,
		String worldName,
		TaskSummary daily,
		TaskSummary weekly,
		TaskSummary weeklyBoss,
		TaskSummary monthlyBoss,
		boolean hasRecords,
		TaskSummary seasonBoss
) implements Serializable {
	public SchedulerCharacterSummaryResponse(Long characterId, String characterName, Integer characterLevel,
			String characterClass, String characterImage, String worldName, TaskSummary daily, TaskSummary weekly,
			TaskSummary weeklyBoss, TaskSummary monthlyBoss, boolean hasRecords) {
		this(characterId, characterName, characterLevel, characterClass, characterImage, worldName,
				daily, weekly, weeklyBoss, monthlyBoss, hasRecords, null);
	}

}
