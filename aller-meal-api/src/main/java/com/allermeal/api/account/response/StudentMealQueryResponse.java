package com.allermeal.api.account.response;

import com.allermeal.api.meal.response.PublicMealTargetResponse;
import com.allermeal.application.student.StudentMealQueryResult;
import com.allermeal.domain.student.StudentAllergenStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record StudentMealQueryResponse(
	UUID schoolId, long profileVersion, StudentAllergenStatus allergenStatus,
	LocalDate rangeStart, LocalDate rangeEnd, String collectionStatus, Integer retryAfterSeconds,
	List<StudentMealResponse> meals, List<PublicMealTargetResponse> pendingTargets
) {
	public static StudentMealQueryResponse from(StudentMealQueryResult result) {
		return new StudentMealQueryResponse(result.schoolId().value(), result.profileVersion(), result.allergenStatus(),
			result.rangeStart(), result.rangeEnd(), result.collectionStatus().name(), result.retryAfterSeconds(),
			result.meals().stream().map(StudentMealResponse::from).toList(),
			result.pendingTargets().stream().map(PublicMealTargetResponse::from).toList());
	}
}
