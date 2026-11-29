package com.allermeal.api.meal.response;

import com.allermeal.application.meal.PersonalizedMealQueryResult;
import com.allermeal.domain.student.StudentAllergenStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record PersonalizedMealQueryResponse(
	UUID childId,
	UUID schoolId,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) long profileVersion,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) StudentAllergenStatus allergenStatus,
	LocalDate rangeStart,
	LocalDate rangeEnd,
	String collectionStatus,
	Integer retryAfterSeconds,
	List<PersonalizedMealResponse> meals,
	List<PublicMealTargetResponse> pendingTargets
) {

	public static PersonalizedMealQueryResponse from(PersonalizedMealQueryResult result) {
		return new PersonalizedMealQueryResponse(
			result.childProfileId().value(),
			result.schoolId().value(),
			result.profileVersion(),
			result.allergenStatus(),
			result.rangeStart(),
			result.rangeEnd(),
			result.collectionStatus().name(),
			result.retryAfterSeconds(),
			result.meals().stream().map(PersonalizedMealResponse::from).toList(),
			result.pendingTargets().stream().map(PublicMealTargetResponse::from).toList());
	}
}
