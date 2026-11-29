package com.allermeal.api.account.response;

import com.allermeal.application.student.StudentAllergenResult;
import com.allermeal.domain.student.StudentAllergenStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public record StudentAllergenResponse(
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) StudentAllergenStatus status,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Integer> allergenCodes,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) Instant updatedAt
) {
	public static StudentAllergenResponse from(StudentAllergenResult result) {
		return new StudentAllergenResponse(result.status(), result.allergenCodes(), result.updatedAt());
	}
}
