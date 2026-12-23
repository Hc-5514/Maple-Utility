package com.maple.utility.dto.response;

import java.io.Serializable;
import java.util.List;

public record SchedulerBossDetailResponse(
		List<SchedulerBossResponse> weeklyBosses,
		List<SchedulerBossResponse> monthlyBosses,
		boolean weeklyCustomizable,
		boolean monthlyCustomizable,
		boolean weeklyClearMode,
		boolean monthlyClearMode,
		List<SchedulerBossResponse> seasonBosses,
		List<BossCandidateResponse> seasonCandidates
) implements Serializable {
	public SchedulerBossDetailResponse(List<SchedulerBossResponse> weeklyBosses, List<SchedulerBossResponse> monthlyBosses,
			boolean weeklyCustomizable, boolean monthlyCustomizable) {
		this(weeklyBosses, monthlyBosses, weeklyCustomizable, monthlyCustomizable, false, false, List.of(), List.of());
	}

}
